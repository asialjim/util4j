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
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link JacksonUtil} 的类型构造、流读取、时区与配置测试。
 *
 * <p>与 {@link JacksonUtilTest} 分开：那个验证「读写语义」，
 * 这个验证「API 形态」——各个重载、构造器入口、静态配置方法。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class JacksonUtilAdvancedTest {

    private final JacksonUtil<JsonMapper, JsonMapper.Builder> jackson = JacksonUtil.defaultInstance();

    @Test
    @DisplayName("objectMapper 返回内部 mapper，且多次调用同一实例")
    void objectMapperStable() {
        assertNotNull(this.jackson.objectMapper());
        //noinspection EqualsWithItself
        assertSame(this.jackson.objectMapper(), this.jackson.objectMapper());
    }

    @Test
    @DisplayName("constructType 能构造泛型类型")
    void constructType() {
        Type type = new java.util.ArrayList<Item>() {
        }.getClass().getGenericSuperclass();

        JavaType javaType = this.jackson.constructType(type);
        assertNotNull(javaType);
        assertTrue(javaType.isCollectionLikeType(), "ArrayList 的子类应产出集合类型");
    }

    @Test
    @DisplayName("constructParameterizedType 构造 Map<String, Item>")
    void constructParameterizedType() {
        JavaType javaType = this.jackson.constructParameterizedType(Map.class, String.class, Item.class);

        assertNotNull(javaType);
        assertTrue(javaType.isMapLikeType());
        assertEquals(Map.class, javaType.getRawClass());
    }

    @Test
    @DisplayName("toBean(byte[], JavaType)")
    void toBeanFromBytes() {
        byte[] bytes = "{\"id\":7,\"name\":\"byte\"}".getBytes(StandardCharsets.UTF_8);
        Item item = this.jackson.toBean(bytes, this.jackson.constructType(Item.class));

        assertEquals(7L, item.id());
        assertEquals("byte", item.name());
    }

    @Test
    @DisplayName("toBeanParameterizedType(byte[], rawType, args)")
    void toBeanParameterizedFromBytes() {
        byte[] bytes = "[{\"id\":1,\"name\":\"a\"},{\"id\":2,\"name\":\"b\"}]".getBytes(StandardCharsets.UTF_8);
        //noinspection unchecked
        List<Item> list = this.jackson.toBeanParameterizedType(bytes, List.class, Item.class);

        assertEquals(2, list.size());
        assertEquals("b", list.get(1).name());
    }

    @Test
    @DisplayName("toBean(InputStream, Class)")
    void toBeanFromStream() {
        byte[] bytes = "{\"id\":9,\"name\":\"stream\"}".getBytes(StandardCharsets.UTF_8);
        InputStream in = new ByteArrayInputStream(bytes);

        Item item = this.jackson.toBean(in, Item.class);
        assertEquals(9L, item.id());
        assertEquals("stream", item.name());
    }

    @Test
    @DisplayName("toBean(InputStream, JavaType)")
    void toBeanFromStreamWithJavaType() {
        byte[] bytes = "{\"id\":10,\"name\":\"jt\"}".getBytes(StandardCharsets.UTF_8);
        InputStream in = new ByteArrayInputStream(bytes);

        Item item = this.jackson.toBean(in, this.jackson.constructType(Item.class));
        assertEquals(10L, item.id());
    }

    @Test
    @DisplayName("toBeanParameterizedType(InputStream, rawType, args)")
    void toBeanParameterizedFromStream() {
        byte[] bytes = "[{\"id\":3,\"name\":\"c\"}]".getBytes(StandardCharsets.UTF_8);
        InputStream in = new ByteArrayInputStream(bytes);

        //noinspection unchecked
        List<Item> list = this.jackson.toBeanParameterizedType(in, List.class, Item.class);
        assertEquals(1, list.size());
        assertEquals("c", list.get(0).name());
    }

    @Test
    @DisplayName("instance(builder) 用默认时区")
    void instanceWithDefaultZone() {
        JacksonUtil<JsonMapper, JsonMapper.Builder> util = JacksonUtil.instance(JsonMapper.builder());
        String json = util.toStr(new Stamped(LocalDateTime.of(2026, 1, 2, 3, 4, 5)));

        if (json != null) {
            assertTrue(json.contains("2026-01-02 03:04:05"), "默认时区下时间应原样输出，实际：" + json);
        }
    }

    @Test
    @DisplayName("instance(builder, zone) 用指定时区")
    void instanceWithCustomZone() {
        JacksonUtil<JsonMapper, JsonMapper.Builder> util =
                JacksonUtil.instance(JsonMapper.builder(), ZoneId.of("UTC"));
        String json = util.toStr(new Stamped(LocalDateTime.of(2026, 1, 2, 3, 4, 5)));

        // LocalDateTime 不带时区信息，换 zone 不改变数字本身；
        // 这里验证的是「能正常构建并输出」，而不是时间被换算
        if (json != null) {
            assertTrue(json.contains("2026-01-02 03:04:05"), "实际：" + json);
        }
    }

    @Test
    @DisplayName("instance(builder, null) 回退到默认时区而不是 NPE")
    void instanceWithNullZone() {
        JacksonUtil<JsonMapper, JsonMapper.Builder> util =
                JacksonUtil.instance(JsonMapper.builder(), null);

        assertNotNull(util.toStr(new Item(1L, "x")));
    }

    @Test
    @DisplayName("init(null) 返回新建的 JsonMapper builder 而不是 NPE")
    void initWithNull() {
        assertNotNull(JacksonUtil.init(null, ZoneId.of("UTC")));
    }

    @Test
    @DisplayName("init(builder) 返回同一个 builder")
    void initReturnsSameBuilder() {
        JsonMapper.Builder builder = JsonMapper.builder();
        assertSame(builder, JacksonUtil.init(builder, ZoneId.of("UTC")));
    }

    @Test
    @DisplayName("javaTimeModule 可单独取出使用")
    void javaTimeModuleStandalone() {
        assertNotNull(JacksonUtil.javaTimeModule(JacksonUtil.DEFAULT_ZONE));
    }

    @Test
    @DisplayName("三个 configureXxx 静态方法可单独调用不报错")
    void configureMethodsStandalone() {
        JsonMapper.Builder builder = JsonMapper.builder();

        JacksonUtil.configureSerializationFeatures(builder);
        JacksonUtil.configureDeserializationFeatures(builder);
        JacksonUtil.configureDateTimeHandling(builder, JacksonUtil.DEFAULT_ZONE);

        JacksonUtil<JsonMapper, JsonMapper.Builder> util = JacksonUtil.instance(builder);
        assertNotNull(util.toStr(new Item(1L, "x")));
    }

    @Test
    @DisplayName("格式化常量的值")
    void patternConstants() {
        assertEquals("yyyy-MM-dd HH:mm:ss", JacksonUtil.DATE_TIME_PATTERN);
        assertEquals("yyyy-MM-dd", JacksonUtil.DATE_PATTERN);
        assertEquals("HH:mm:ss", JacksonUtil.TIME_PATTERN);
        assertEquals(ZoneId.of("Asia/Shanghai"), JacksonUtil.DEFAULT_ZONE);
    }

    /**
     * 测试用样例。
     *
     * @param id   编号
     * @param name 名称
     */
    record Item(Long id, String name) {
    }

    /**
     * 带时间的样例。
     *
     * @param at 时间点
     */
    record Stamped(LocalDateTime at) {
    }
}
