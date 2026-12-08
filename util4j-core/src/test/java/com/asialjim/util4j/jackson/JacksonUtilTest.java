/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.asialjim.util4j.jackson;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link JacksonUtil} 的读写测试。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class JacksonUtilTest {

    private final JacksonUtil<?, ?> jackson = JacksonUtil.defaultInstance();

    @Test
    @DisplayName("对象 round-trip")
    void roundTrip() {
        Sample source = new Sample(1L, "张三", 9900L);

        String json = this.jackson.toStr(source);
        if (json != null) {
            assertTrue(json.contains("\"id\":1"));
            assertTrue(json.contains("\"name\":\"张三\""));
        }

        Sample back = this.jackson.toBean(json, Sample.class);
        assertEquals(source.id(), back.id());
        assertEquals(source.name(), back.name());
        assertEquals(source.amount(), back.amount());
    }

    @Test
    @DisplayName("时间字段按固定 pattern 输出")
    void dateTimeFormat() {
        Sample source = new Sample(1L, "张三", 100L,
                LocalDateTime.of(2026, 12, 7, 16, 30, 45),
                LocalDate.of(2026, 12, 7),
                LocalTime.of(16, 30, 45));

        String json = this.jackson.toStr(source);

        if (json != null) {
            assertTrue(json.contains("\"2026-12-07 16:30:45\""), "LocalDateTime 应为 yyyy-MM-dd HH:mm:ss，实际：" + json);
            assertTrue(json.contains("\"2026-12-07\""), "LocalDate 应为 yyyy-MM-dd");
            assertTrue(json.contains("\"16:30:45\""), "LocalTime 应为 HH:mm:ss");
        }
    }

    @Test
    @DisplayName("时间字段 round-trip")
    void dateTimeRoundTrip() {
        Sample source = new Sample(1L, "x", 1L,
                LocalDateTime.of(2026, 12, 7, 16, 30, 45),
                LocalDate.of(2026, 12, 7),
                LocalTime.of(16, 30, 45));

        Sample back = this.jackson.toBean(this.jackson.toStr(source), Sample.class);

        assertEquals(source.createdAt(), back.createdAt());
        assertEquals(source.birthday(), back.birthday());
        assertEquals(source.alarmAt(), back.alarmAt());
    }

    @Test
    @DisplayName("未知字段不报错")
    void unknownFieldsIgnored() {
        String json = "{\"id\":1,\"name\":\"a\",\"amount\":2,\"unknown\":\"ignored\"}";
        Sample bean = this.jackson.toBean(json, Sample.class);
        assertEquals(1L, bean.id());
        assertEquals("a", bean.name());
    }

    @Test
    @DisplayName("空串绑定到非 String 类型时按 null 处理")
    void emptyStringAsNull() {
        // ACCEPT_EMPTY_STRING_AS_NULL_OBJECT 影响的是对象/数值类型；
        // String 字段的空串本来就是合法值，不会被转成 null
        String json = "{\"id\":1,\"name\":\"\",\"amount\":\"\"}";
        Sample bean = this.jackson.toBean(json, Sample.class);

        assertNull(bean.amount(), "Long 字段收到空串应变成 null");
        assertEquals("", bean.name(), "String 字段的空串保持原样");
    }

    @Test
    @DisplayName("外层多一层引号会被剥掉")
    void unwrapQuotedJson() {
        Sample source = new Sample(1L, "张三", 100L);
        // 把 JSON 再当字符串序列化一次，得到 "{\"id\":1,...}" 这种形态
        String wrapped = this.jackson.toStr(this.jackson.toStr(source));
        if (wrapped != null) {
            assertTrue(wrapped.startsWith("\""), "前置条件：外层应有一层引号，实际 " + wrapped);
        }

        Sample back = this.jackson.toBean(wrapped, Sample.class);
        assertEquals(1L, back.id());
        assertEquals("张三", back.name());
    }

    @Test
    @DisplayName("toStr(null) 返回 null 而不是字符串 null")
    void toStrNull() {
        assertNull(this.jackson.toStr(null));
    }

    @Test
    @DisplayName("转 List")
    void toList() {
        String json = "[{\"id\":1,\"name\":\"a\",\"amount\":10},{\"id\":2,\"name\":\"b\",\"amount\":20}]";
        List<Sample> list = this.jackson.toList(json, Sample.class);

        assertEquals(2, list.size());
        assertEquals(1L, list.get(0).id());
        assertEquals("b", list.get(1).name());
    }

    @Test
    @DisplayName("转 Map")
    void toMap() {
        String json = "{\"first\":{\"id\":1,\"name\":\"a\",\"amount\":10}}";
        Map<String, Sample> map = this.jackson.toMap(json, Sample.class);

        assertEquals(1, map.size());
        assertNotNull(map.get("first"));
        assertEquals(1L, map.get("first").id());
    }

    @Test
    @DisplayName("TypeReference 泛型")
    void typeReference() {
        String json = "[{\"id\":1,\"name\":\"a\",\"amount\":10}]";
        List<Sample> list = this.jackson.toBean(json, new TypeReference<List<Sample>>() {
        });

        assertEquals(1, list.size());
        assertEquals("a", list.get(0).name());
    }

    @Test
    @DisplayName("空对象不因 FAIL_ON_EMPTY_BEANS 报错")
    void emptyBeanSerializable() {
        String json = this.jackson.toStr(new Empty());
        assertNotNull(json);
        assertEquals("{}", json);
    }

    /**
     * 测试用样例。
     *
     * @param id        编号
     * @param name      姓名
     * @param amount    金额
     * @param createdAt 创建时间
     * @param birthday  生日
     * @param alarmAt   提醒时间
     */
    record Sample(Long id, String name, Long amount,
                  LocalDateTime createdAt, LocalDate birthday, LocalTime alarmAt) {

        Sample(Long id, String name, Long amount) {
            this(id, name, amount, null, null, null);
        }
    }

    /**
     * 没有任何属性的类型。
     */
    static final class Empty {
    }
}
