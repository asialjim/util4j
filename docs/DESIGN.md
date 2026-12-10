# util4j 设计决策

记录"为什么这样做"，以及被放弃的替代方案。

---

## D1：为什么提供 `verify*` 而不是让调用方自己比较

**问题**

如果只提供 `hmacSha256*(...)`，调用方自然会把验证写成：

```java
String expected = HmacUtil.hmacSha256Base64(key, data);
if (expected.equals(received)) { ... }        // ← 有问题
```

`String.equals` 和 `Arrays.equals` 都在**第一个不同的字节处返回**。攻击者可以通过测量响应时间，逐字节试探出正确的 MAC——这是经典的 timing attack。

**决策**

提供 `verify*(key, data, mac)`，内部用 `java.security.MessageDigest.isEqual`（常量时间实现）。调用方拿不到"自己比较"的机会。

同时保留 `isEqual(expected, actual)` 供需要自己组织比较逻辑时使用，但它也走常量时间。

**代价**

多出 6 个 `verify*` 重载（`byte[]`/`String` 密钥 × `byte[]`/`String` 消息 × 字节/Base64 MAC）。这个代价远小于"用户写错"的代价。

---

## D2：为什么令牌是四段而不是三段

常见的轻量令牌是 `subject.timestamp.mac` 三段。`util4j` 多了一段随机数：

```text
Base64(subject) . Base64(random 9B) . Base64(relativeSecond 4B) . Base64(MAC 12B)
```

**原因**：没有随机数时，同一个主体在同一秒内签发的令牌完全相同。这会导致：

- 令牌可被重放（虽然有时效窗口限制）
- 无法实现"一次性令牌"语义
- 无法在日志中区分两次不同的签发

9 字节随机数给到 72 位熵，碰撞概率可忽略。

---

## D3：为什么时间戳用相对基准

绝对秒级时间戳（如 `1733745600`）需要 5 字节才能表示，用 4 字节会在 2106 年溢出。

`TokenUtil` 减去一个固定基准 `EPOCH_BASE_SECONDS = 1726000000`（2024-09-11 附近），偏移量 4 字节足够用一百多年：

```java
int relative = (int) (nowEpochSecond - EPOCH_BASE_SECONDS);
```

**代价**：令牌与基准常量绑定，改变基准会让所有旧令牌失效。对一个 SNAPSHOT 阶段的库来说可接受；正式发布后不应再改。

---

## D4：为什么 MAC 截断到 12 字节

完整 HMAC-SHA256 是 32 字节，Base64 后 43 个字符。截断到 12 字节（96 位）后是 16 个字符。

**安全性**：96 位 MAC 空间下，伪造成功的概率是 2⁻⁹⁶，远低于暴力破解的有效界限。

**收益**：令牌整体短 27 个字符，放进 URL 或 HTTP 头时明显更友好。

**注意**：截断不改变"必须用常量时间比较"的要求——比较的是 12 字节，短路泄漏依然存在。

---

## D5：为什么密钥不由库管理

`util4j` 的所有方法都要求调用方传入 `secret`，库不读环境变量、不读配置文件、不生成密钥、不提供默认值。

**原因**

密钥管理是**部署决策**，不是库决策：

- 密钥从哪来（环境变量 / KMS / 配置文件 / 硬件模块）
- 如何轮换
- 如何区分环境

这些问题的答案因应用而异。库一旦内置了"读 `APP_SECRET` 环境变量"之类的默认行为，就会：

1. 强制所有使用者接受这个约定
2. 让"忘了配环境变量"变成静默的不安全默认值
3. 无法支持密钥轮换和多密钥并存

**代价**

调用方必须自己写密钥来源代码。这是有意的摩擦——密钥是安全边界，值得多写几行。

---

## D6：为什么没有 `md5` / `sha1` / `des` 这类方法

**不提供被破解的算法。** 即使调用方只想算个文件校验和，也有更好的选择（`sha256`、`zip` 自带的 CRC）。

如果某个老系统必须对接 MD5，那是那个系统的适配层该解决的问题，不该由通用工具库纵容。

---

## D7：`JacksonUtil` 为什么是泛型的

Jackson 2 和 Jackson 3 的 API 不兼容：

| | Jackson 2 | Jackson 3 |
|---|---|---|
| 核心类 | `ObjectMapper` | `JsonMapper` |
| 构建 | `new ObjectMapper()` / `builder()` | 仅 `JsonMapper.builder()` |
| 包名 | `com.fasterxml.jackson` | `tools.jackson` |

用泛型参数化 `JacksonUtil<M extends ObjectMapper, B extends MapperBuilder<M, B>>`，可以在两个版本间共享大部分实现，而不需要：

- 维护两份重复代码
- 引入反射（会失去编译期检查）
- 分别发布两个 artifact

**代价**：调用方要写完整的类型参数 `JacksonUtil<JsonMapper, JsonMapper.Builder>`。用 `defaultInstance()` 可以绕过。

---

## D8：为什么 `JacksonUtil` 的日期处理是可配置的

`DEFAULT_ZONE = ZoneId.systemDefault()` 作为默认值，但允许覆盖。

**原因**：跨时区的分布式系统里，`systemDefault` 是 bug 的温床——同一份数据在不同机器上序列化出不同的字符串。允许显式指定时区让调用方能在发现问题时修正。

**为什么默认值还是 `systemDefault`**：单机应用占多数，强制要求指定时区会让简单场景变复杂。默认值符合直觉，异常场景显式覆盖。
