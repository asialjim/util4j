# util4j

> 零配置、无状态、拿来即用的 Java 工具集。所有方法都是静态的，不读环境变量、不读配置文件、不生成密钥。

`util4j` 只做一件事：把那些"每个项目都要重写一遍、每次重写都可能写错"的工具代码，写成一次正确的。

它不试图成为第二个 Guava 或 Apache Commons——只覆盖**安全敏感**和**容易写错**的那部分。

---

## 它解决什么问题

| 你本来会这么写 | 问题 |
|---|---|
| `Arrays.equals(mac, expected)` | 短路比较，攻击者能按响应时间逐字节试探 |
| `Instant.now().toEpochMilli()` 塞进 token | 令牌臃肿，且过期判断散落在各处 |
| 每个项目自己 `new ObjectMapper()` | 日期格式、时区、忽略未知字段的配置各写一遍，行为不一致 |
| 自己实现 HMAC | IV、编码、密钥长度处理极易出错 |

---

## 特性

**`HmacUtil` — 常量时间的安全比较**

- `hmacSha256*` 系列：字节 / Base64 输出，密钥和消息都支持 `String` 与 `byte[]`
- `verify*` 系列：**一步完成"重算 + 比较"**，内部强制走常量时间比较
- `isEqual`：单纯比较两个已知 MAC，同样是常量时间

**`TokenUtil` — 自包含的短期凭证**

- 四段结构，Base64 URL-safe 无填充，可直接放进 URL
- MAC 覆盖主体、随机数、时间戳——任一段被篡改都会校验失败
- 服务端**零存储**，不需要会话表
- 时间戳用相对基准，令牌比直接存绝对秒数更短

**`JacksonUtil` — 一致的 JSON 行为**

- 统一的日期时间格式（`yyyy-MM-dd HH:mm:ss`）与可配置时区
- Jackson 2 / 3 双版本适配（泛型参数化，`JacksonUtil<M extends ObjectMapper, B extends MapperBuilder<M, B>>`）
- 支持反序列化到泛型类型（`List<User>`、`Map<String, Object>`）
- Jackson 依赖是 `optional`——不用 JSON 的项目不会被动引入

---

## 安装

```xml
<dependency>
    <groupId>com.asialjim</groupId>
    <artifactId>util4j-core</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

依赖：Jackson、Apache Commons Lang3。

---

## 快速开始

### HMAC：算出与验证

```java
import com.asialjim.util4j.crypto.HmacUtil;

String key  = "your-secret-key";
String data = "order-no-20241209-001";

// 算 Base64 形态的 MAC（适合放进 HTTP 头或 JSON）
String mac = HmacUtil.hmacSha256Base64(key, data);

// 验证：一步到位，内部是常量时间比较
boolean ok = HmacUtil.verifyBase64(key, data, mac);
```

> **别自己比较 MAC。** 写 `mac.equals(expected)` 或 `Arrays.equals(...)` 都会短路返回，
> 攻击者能通过响应时间差逐字节猜出正确的 MAC。用 `verify*`，或者至少用 `isEqual`。

### Token：签发与校验

```java
import com.asialjim.util4j.crypto.TokenUtil;

byte[] secret = "at-least-16-bytes-secret".getBytes(StandardCharsets.UTF_8);

// 签发：主体是任意字符串（用户 ID、邮箱、订单号都行）
String token = TokenUtil.create(secret, "user-10086");

// 校验：token 有效且在 5 分钟内则返回主体
Optional<String> subject = TokenUtil.verify(secret, token, 300);

subject.ifPresentOrElse(
    uid -> System.out.println("认证通过: " + uid),
    ()  -> System.out.println("token 无效或已过期")
);
```

令牌是自包含的——服务端不需要存任何东西：

```text
Base64(subject) . Base64(random 9B) . Base64(relativeSecond 4B) . Base64(MAC 12B)
                 └────────── MAC 覆盖这三段 ──────────┘
```

### JSON：统一的序列化行为

```java
import com.asialjim.util4j.jackson.JacksonUtil;

JacksonUtil<JsonMapper, JsonMapper.Builder> json = JacksonUtil.defaultInstance();

// 序列化
String s = json.toStr(order);

// 反序列化
Order back = json.toBean(s.getBytes(StandardCharsets.UTF_8), json.constructType(Order.class));

// 泛型类型
List<Order> list = json.toBeanParameterizedType(bytes, ArrayList.class, Order.class);
```

---

## 模块

| 模块 | 内容 |
|---|---|
| `util4j-core` | `crypto`（HMAC、Token）、`jackson`（JSON） |

---

## 设计取向

**密钥不由库管理。** 所有方法都要求调用方传入 `secret`。库不读环境变量、不读配置文件、不生成密钥、也不提供默认值——密钥从哪来是应用层的决定。

**不做"便利 API"。** 没有 `HmacUtil.md5(...)` 这种会被误用的方法。算法名写进口方法名里，用错一眼就能看见。

**依赖极少。** 只有 Jackson 和 Commons Lang3，不引入 Spring、不打日志。

---

## 文档

| 文档 | 内容 |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 模块划分、依赖关系、与其它项目的关系 |
| [docs/CRYPTO.md](docs/CRYPTO.md) | HMAC 与短期凭证：方法矩阵、令牌结构、密钥要求 |
| [docs/JACKSON.md](docs/JACKSON.md) | JacksonUtil：多实例、双版本适配、时区陷阱 |
| [docs/DESIGN.md](docs/DESIGN.md) | 设计决策与取舍：为什么这样实现 |

---

## 构建

```bash
mvn test
```

---

## License

Apache License 2.0 — 见 [LICENSE](LICENSE)
