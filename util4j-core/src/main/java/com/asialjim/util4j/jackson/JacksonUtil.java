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

import org.apache.commons.lang3.StringUtils;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.*;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalTimeDeserializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateSerializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.ext.javatime.ser.LocalTimeSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.io.InputStream;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;

/**
 * 基于 Jackson 3 的序列化工具。
 *
 * <p>形态是「一个持有 {@link ObjectMapper} 的实例」，而不是纯静态类——这样同一个工具
 * 能服务多个不同配置的 mapper（Web 层的、Redis 存值的、外部对接的）。
 *
 * <p><b>Jackson 3 与 2 的差异</b>（照着 Jackson 2 的写法会编译不过的地方）：
 * <ul>
 *   <li>包名 {@code com.fasterxml.jackson} → {@code tools.jackson}</li>
 *   <li>时间戳开关从 {@code SerializationFeature} 移到 {@code DateTimeFeature}</li>
 *   <li>配置方法从 {@code setXxx} / {@code registerModules} 改为
 *       {@code defaultXxx} / {@code addModules}</li>
 *   <li>JSR-310 序列化器在 {@code tools.jackson.databind.ext.javatime} 下</li>
 *   <li>异常 {@code JacksonException} 是非受检的，读写方法不需要 try-catch</li>
 * </ul>
 *
 * <p><b>关于日期格式</b>：Jackson 3 内置了 {@code java.time} 支持（不需要 Jdk8 / JavaTime
 * 模块），但默认输出是 ISO-8601。要 {@code yyyy-MM-dd HH:mm:ss} 仍然得注册自定义序列化器，
 * 这就是 {@link #javaTimeModule(ZoneId)} 存在的原因。
 *
 * <p><b>为什么所有配置入口都接受 {@code MapperBuilder} 而不是 {@code ObjectMapper}</b>：
 * Jackson 3 的 {@code ObjectMapper} 是<b>不可变</b>的，构建完成后所有配置冻结，
 * 没有 {@code disable} / {@code registerModule} 这类方法。想改配置只能重新 build，
 * 所以本类只在构建前介入。拿一个已建好的 mapper 过来是改不了的。
 *
 * <p>需要给已有配置追加本类的规则时，用宿主框架的构建器定制点：
 * Spring Boot 里是 {@code JsonMapperBuilderCustomizer}。
 *
 * <p><b>依赖说明</b>：本类需要 Jackson 3，但 {@code util4j-core} 把它声明为 optional——
 * 不用本类的项目不会引入 Jackson。
 *
 * @param <M> mapper 类型，如 {@code JsonMapper} / {@code XmlMapper}
 * @param <B> builder 类型，与 {@code M} 配对
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public abstract class JacksonUtil<M extends ObjectMapper, B extends MapperBuilder<M, B>> {

    /**
     * 默认时区。
     *
     * <p><b>跟随运行环境</b>，取自 {@link ZoneId#systemDefault()}——工具库不替使用方
     * 决定业务时区。这个常量只用于 {@link #instance(MapperBuilder)} 这类便利重载，
     * 需要指定时区走 {@link #instance(MapperBuilder, ZoneId)}。
     *
     * <p>注意 {@code ZoneId.systemDefault()} 读的是 JVM 时区，而 JVM 时区默认取自
     * 操作系统。容器镜像通常默认 UTC，需要东八区请在部署时设 {@code TZ} 环境变量或
     * {@code -Duser.timezone=Asia/Shanghai}。
     */
    public static final ZoneId DEFAULT_ZONE = ZoneId.systemDefault();

    /**
     * 日期时间格式。
     */
    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    /**
     * 日期格式。
     */
    public static final String DATE_PATTERN = "yyyy-MM-dd";

    /**
     * 时间格式。
     */
    public static final String TIME_PATTERN = "HH:mm:ss";

    /**
     * 构建器，保留下来便于派生新实例。
     */
    protected final MapperBuilder<M, B> builder;

    /**
     * 已构建的 mapper。
     */
    protected final M mapper;

    /**
     * @param builder 已配置好的构建器
     */
    protected JacksonUtil(MapperBuilder<M, B> builder) {
        this.builder = Objects.requireNonNull(builder, "builder 不能为空");
        this.mapper = builder.build();
    }

    /**
     * 用默认配置和默认时区创建实例。
     *
     * @param builder 构建器
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     * @return 工具实例
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> JacksonUtil<M, B> instance(
            MapperBuilder<M, B> builder) {
        return instance(builder, DEFAULT_ZONE);
    }

    /**
     * 用默认配置和指定时区创建实例。
     *
     * @param builder 构建器
     * @param zone    时区，{@code null} 时用 {@link #DEFAULT_ZONE}
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     * @return 工具实例
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> JacksonUtil<M, B> instance(
            MapperBuilder<M, B> builder, ZoneId zone) {
        return new JacksonUtil<>(init(builder, zone)) {
        };
    }

    /**
     * 开箱可用：{@code JsonMapper} + 默认配置 + 默认时区。
     *
     * @return 工具实例
     */
    public static JacksonUtil<JsonMapper, JsonMapper.Builder> defaultInstance() {
        return instance(JsonMapper.builder());
    }

    /**
     * 把统一配置应用到构建器上，时区用 {@link #DEFAULT_ZONE}。
     *
     * @param builder 构建器，{@code null} 时新建一个 {@code JsonMapper} 的
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     * @return 同一个构建器
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> MapperBuilder<M, B> init(
            MapperBuilder<M, B> builder) {
        return init(builder, DEFAULT_ZONE);
    }

    /**
     * 把统一配置应用到构建器上。
     *
     * @param builder 构建器，{@code null} 时新建一个 {@code JsonMapper} 的
     * @param zone    时区
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     * @return 同一个构建器
     */
    @SuppressWarnings("unchecked")
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> MapperBuilder<M, B> init(
            MapperBuilder<M, B> builder, ZoneId zone) {

        if (Objects.isNull(builder))
            return (MapperBuilder<M, B>) JsonMapper.builder();

        configureSerializationFeatures(builder);
        configureDeserializationFeatures(builder);
        configureDateTimeHandling(builder, Objects.isNull(zone) ? DEFAULT_ZONE : zone);
        return builder;
    }

    /**
     * 序列化特性。
     *
     * @param builder 构建器
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> void configureSerializationFeatures(
            MapperBuilder<M, B> builder) {
        // 空对象不报错：很多响应体就是没有属性的 POJO
        builder.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
        // 日期输出成字符串而不是 epoch 数字
        builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    /**
     * 反序列化特性。
     *
     * @param builder 构建器
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> void configureDeserializationFeatures(
            MapperBuilder<M, B> builder) {
        // 上游多给字段不应该让解析失败
        builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        // 但 @JsonIgnore 的字段若出现在报文里要报出来，避免契约漂移
        builder.enable(DeserializationFeature.FAIL_ON_IGNORED_PROPERTIES);
        // 时间戳按毫秒读，不按纳秒
        builder.disable(DateTimeFeature.READ_DATE_TIMESTAMPS_AS_NANOSECONDS);
        // 空串当作 null，兼容前端把可选字段填成 ""
        builder.enable(DeserializationFeature.ACCEPT_EMPTY_STRING_AS_NULL_OBJECT);
        // 解析失败时带上源位置，便于定位
        builder.enable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION);
    }

    /**
     * 日期时间处理。
     *
     * @param builder 构建器
     * @param zone    时区
     * @param <M>     mapper 类型
     * @param <B>     builder 类型
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> void configureDateTimeHandling(
            MapperBuilder<M, B> builder, ZoneId zone) {

        TimeZone timeZone = TimeZone.getTimeZone(zone);

        SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_TIME_PATTERN);
        dateFormat.setTimeZone(timeZone);

        builder.defaultTimeZone(timeZone);
        builder.defaultDateFormat(dateFormat);
        builder.addModules(javaTimeModule(zone));
    }

    /**
     * 自定义 {@code java.time} 模块。
     *
     * <p>Jackson 3 内置了 {@code java.time} 的读写能力，但默认是 ISO-8601。
     * 这里用固定 pattern 覆盖，让接口上的时间字段稳定为
     * {@code yyyy-MM-dd HH:mm:ss} / {@code yyyy-MM-dd} / {@code HH:mm:ss}。
     *
     * @param zone 时区
     * @param <M>  mapper 类型
     * @param <B>  builder 类型
     * @return 模块
     */
    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> JacksonModule javaTimeModule(
            ZoneId zone) {

        DateTimeFormatter dateTime = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN).withZone(zone);
        DateTimeFormatter date = DateTimeFormatter.ofPattern(DATE_PATTERN).withZone(zone);
        DateTimeFormatter time = DateTimeFormatter.ofPattern(TIME_PATTERN).withZone(zone);

        SimpleModule module = new SimpleModule("util4j-java-time");
        module.addSerializer(new LocalDateTimeSerializer(dateTime));
        module.addSerializer(new LocalDateSerializer(date));
        module.addSerializer(new LocalTimeSerializer(time));

        module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(dateTime));
        module.addDeserializer(LocalDate.class, new LocalDateDeserializer(date));
        module.addDeserializer(LocalTime.class, new LocalTimeDeserializer(time));
        return module;
    }


    /**
     * @return 内部的 {@link ObjectMapper}
     */
    public M objectMapper() {
        return this.mapper;
    }

    /**
     * 通用类型。
     *
     * @param type 反射类型
     * @return {@link JavaType}
     */
    public final JavaType constructType(Type type) {
        return objectMapper().getTypeFactory().constructType(type);
    }

    /**
     * 参数化类型，例如 {@code Map<String, User>}。
     *
     * @param rawType 原始类型
     * @param args    类型实参
     * @return {@link JavaType}
     */
    public final JavaType constructParameterizedType(Class<?> rawType, Class<?>... args) {
        return objectMapper().getTypeFactory().constructParametricType(rawType, args);
    }

    /**
     * 对象转 JSON。
     *
     * <p>{@code null} 原样返回 {@code null}，而不是字符串 {@code "null"}——
     * 后者会让 {@code if (json == null)} 判断失效。
     *
     * @param bean 待序列化对象
     * @return JSON 字符串
     */
    public final String toStr(Object bean) {
        if (Objects.isNull(bean))
            return null;
        return objectMapper().writeValueAsString(bean);
    }

    /**
     * JSON 转对象。
     *
     * @param bytes 字节数组
     * @param type  目标类型
     * @param <T>   目标类型
     * @return 对象
     */
    public final <T> T toBean(byte[] bytes, JavaType type) {
        return objectMapper().readValue(bytes, type);
    }

    /**
     * JSON 转参数化类型。
     *
     * @param bytes   字节数组
     * @param rawType 原始类型
     * @param args    类型实参
     * @param <T>     目标类型
     * @return 对象
     */
    public final <T> T toBeanParameterizedType(byte[] bytes, Class<T> rawType, Class<?>... args) {
        return objectMapper().readValue(bytes, constructParameterizedType(rawType, args));
    }

    /**
     * JSON 流转对象。
     *
     * @param in   输入流
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 对象
     */
    public final <T> T toBean(InputStream in, JavaType type) {
        return objectMapper().readValue(in, type);
    }

    /**
     * JSON 流转参数化类型。
     *
     * @param in      输入流
     * @param rawType 原始类型
     * @param args    类型实参
     * @param <T>     目标类型
     * @return 对象
     */
    public final <T> T toBeanParameterizedType(InputStream in, Class<T> rawType, Class<?>... args) {
        return objectMapper().readValue(in, constructParameterizedType(rawType, args));
    }

    /**
     * JSON 流转对象。
     *
     * @param in   输入流
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 对象
     */
    public final <T> T toBean(InputStream in, Class<T> type) {
        return objectMapper().readValue(in, type);
    }

    /**
     * JSON 转对象。
     *
     * @param json 字符串
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 对象
     */
    public final <T> T toBean(String json, Class<T> type) {
        return objectMapper().readValue(unwrapQuoted(json), type);
    }

    /**
     * JSON 转对象。
     *
     * @param json 字符串
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 对象
     */
    public final <T> T toBean(String json, TypeReference<T> type) {
        return objectMapper().readValue(unwrapQuoted(json), type);
    }

    /**
     * JSON 转对象。
     *
     * @param json 字符串
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 对象
     */
    public final <T> T toBean(String json, JavaType type) {
        return objectMapper().readValue(unwrapQuoted(json), type);
    }

    /**
     * JSON 转 {@code Map}。
     *
     * @param json      字符串
     * @param valueType 值类型
     * @param <T>       值类型
     * @return {@link Map}
     */
    public final <T> Map<String, T> toMap(String json, Class<T> valueType) {
        return objectMapper().readValue(unwrapQuoted(json),
                constructParameterizedType(Map.class, String.class, valueType));
    }

    /**
     * JSON 转 {@code List}。
     *
     * @param json     字符串
     * @param listType 元素类型
     * @param <T>      元素类型
     * @return {@link List}
     */
    public final <T> List<T> toList(String json, Class<T> listType) {
        return objectMapper().readValue(unwrapQuoted(json),
                constructParameterizedType(List.class, listType));
    }

    /**
     * 剥掉外层多余的引号。
     *
     * <p>有些存储（Redis、消息队列）会把 JSON 当字符串再序列化一次，取出来的内容
     * 是 {@code "{\"a\":1}"} 这种形态。这里把它还原成 {@code {"a":1}}。
     *
     * <p><b>不能用 substring 剥引号</b>：被包一层的 JSON 内部是转义的
     * （{@code "{\"a\":1}"}），直接去掉首尾引号只会得到带反斜杠的非法文本。
     * 交给 Jackson 按「JSON 字符串字面量」解析，转义由它还原。
     *
     * <p>用大小写<b>敏感</b>的比较——引号没有大小写之分，用 case-insensitive
     * 只会多一次无意义的小写化。
     *
     * @param json 原始字符串
     * @return 处理后的字符串
     */
    private String unwrapQuoted(String json) {
        if (StringUtils.length(json) < 2)
            return json;
        if (json.charAt(0) == '"' && json.charAt(json.length() - 1) == '"')
            return objectMapper().readValue(json, String.class);
        return json;
    }
}
