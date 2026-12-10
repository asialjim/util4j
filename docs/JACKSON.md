# jackson：JacksonUtil

`com.asialjim.util4j.jackson.JacksonUtil` 是一个**抽象类**，按泛型参数适配 Jackson 2 / 3 两个大版本，统一日期格式与时区行为。

---

## 为什么是实例而不是静态类

```java
JacksonUtil<JsonMapper, JsonMapper.Builder> json = JacksonUtil.defaultInstance();
String s = json.toStr(bean);
```

不是 `JacksonUtil.toStr(bean)` 这种纯静态形态。原因：**一个应用里往往需要多个不同配置的 mapper**。

| 场景 | 需要的配置 |
|---|---|
| Web 层响应 | 日期 `yyyy-MM-dd HH:mm:ss`、忽略未知字段、不抛 null |
| Redis 存值 | 紧凑、不缩进、带类型信息 |
| 第三方对接 | 严格模式、字段名映射、特定日期格式 |

静态工具类只能提供一套配置，逼着调用方在需要差异时自己去 `new ObjectMapper()`——那就绕过了本类的所有保护。

实例形态让不同 mapper 各自持有配置，互不干扰。

---

## 泛型参数

```java
public abstract class JacksonUtil<M extends ObjectMapper, B extends MapperBuilder<M, B>> {
```

这和 Jackson 的两个大版本直接相关：

| | Jackson 2 | Jackson 3 |
|---|---|---|
| 包名 | `com.fasterxml.jackson` | `tools.jackson` |
| Mapper 类 | `ObjectMapper` | `JsonMapper` / `XmlMapper` |
| 构建 | `new ObjectMapper()` 或 `builder()` | **只能** `JsonMapper.builder()` |
| 配置方法 | `setXxx` / `registerModules` | `defaultXxx` / `addModules` |
| 时间戳开关 | `SerializationFeature` | `DateTimeFeature` |
| 异常 | 受检 / 非受检混杂 | `JacksonException` 非受检 |

用泛型参数化，可以在两个版本间共享实现，而不需要维护两份代码或引入反射。

调用方写完整的类型参数比较啰嗦，`defaultInstance()` 是捷径：

```java
// 完整写法
JacksonUtil<JsonMapper, JsonMapper.Builder> json =
    JacksonUtil.instance(JsonMapper.builder());

// 捷径
var json = JacksonUtil.defaultInstance();
```

---

## Jackson 3 的不可变性

这是最容易踩的坑。

Jackson 3 的 `ObjectMapper` **构建完成后所有配置冻结**，没有 `disable()`、`registerModule()` 这类方法。想改配置只能重新 build。

所以本类的所有配置入口都接受 `MapperBuilder`，而不是 `ObjectMapper`：

```java
// 可以
JacksonUtil.init(JsonMapper.builder(), zone);

// 不行——Jackson 3 没有可变配置入口
JacksonUtil.init(existingMapper);
```

需要给已有配置追加本类规则时，用宿主框架的定制点。Spring Boot 里是 `JsonMapperBuilderCustomizer`：

```java
@Bean
JsonMapperBuilderCustomizer util4jJackson() {
    return builder -> JacksonUtil.init(builder, ZoneId.of("Asia/Shanghai"));
}
```

---

## 日期时间处理

**Jackson 3 内置了 `java.time` 支持**，不需要像 Jackson 2 那样注册 `Jdk8Module` / `JavaTimeModule`。但默认输出是 ISO-8601（`2024-12-09T17:30:00`），要 `yyyy-MM-dd HH:mm:ss` 仍得注册自定义序列化器——这就是 `javaTimeModule(ZoneId)` 存在的原因。

```java
public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
public static final String DATE_PATTERN      = "yyyy-MM-dd";
public static final String TIME_PATTERN      = "HH:mm:ss";
```

### 时区

```java
public static final ZoneId DEFAULT_ZONE = ZoneId.systemDefault();
```

**跟随运行环境**，工具库不替使用方决定业务时区。

注意 `ZoneId.systemDefault()` 读的是 JVM 时区，JVM 时区默认取自操作系统。容器镜像通常默认 UTC——需要东八区请在部署时设置：

```bash
docker run -e TZ=Asia/Shanghai ...
# 或
java -Duser.timezone=Asia/Shanghai -jar app.jar
```

需要显式指定时区：

```java
JacksonUtil.instance(JsonMapper.builder(), ZoneId.of("Asia/Shanghai"));
```

**分布式系统里不要依赖默认时区**——同一份数据在不同机器上序列化出不同字符串，是很难排查的 bug。

---

## 常用方法

### 序列化

```java
String toStr(Object bean);
byte[] toBytes(Object bean);        // 部分重载
```

### 反序列化

```java
<T> T toBean(byte[] bytes, JavaType type);
<T> T toBean(InputStream in, JavaType type);
<T> T toBeanParameterizedType(byte[] bytes, Class<T> rawType, Class<?>... args);
```

`JavaType` 由工具类提供构造入口：

```java
JavaType t = json.constructType(Order.class);
JavaType t = json.constructParameterizedType(ArrayList.class, Order.class);
```

用 `JavaType` 而不是 `Class<T>` 是因为泛型信息在运行时被擦除，`toBean(bytes, List.class)` 得不到 `List<Order>`。

---

## 依赖是 optional

`util4j-core` 把 Jackson 声明为 `optional`：

```xml
<dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <optional>true</optional>
</dependency>
```

**不用 `JacksonUtil` 的项目不会引入 Jackson**。如果你的项目只用到 `HmacUtil` 和 `TokenUtil`，不会因为引了 `util4j-core` 就背上 JSON 库。

需要用 `JacksonUtil` 时，自己显式声明 Jackson 依赖——版本由你的项目决定，不被工具库锁定。
