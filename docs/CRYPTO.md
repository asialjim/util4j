# crypto：HMAC 与短期凭证

`com.asialjim.util4j.crypto` 的两个类都围绕**密码学原语的安全使用**——不是教你密码学，而是把"容易用错的地方"封进方法签名里。

---

## HmacUtil

### 为什么只有 HMAC-SHA256

没有 `md5`、没有 `sha1`、没有 `hmacSha256(data, key, "SHA-384")` 这种把算法名当参数的重载。

算法固定写进方法名：

```java
public static final String ALGORITHM = "HmacSHA256";
```

这样可以：

- 编译器能拦住"写错算法名"（字符串参数拦不住）
- 审计时不用逐个调用点检查用的什么算法
- 不可能因为配置错误降级到弱算法

### 方法矩阵

十二个方法，本质是三个维度（密钥类型 × 消息类型 × 输出形态）的组合：

| | 密钥 `byte[]` | 密钥 `String` |
|---|---|---|
| **消息 `byte[]` → 字节** | `hmacSha256(byte[], byte[])` | — |
| **消息 `String` → 字节** | `hmacSha256(byte[], String)` | `hmacSha256(String, String)` |
| **消息 `byte[]` → Base64** | `hmacSha256Base64(byte[], byte[])` | `hmacSha256Base64(String, byte[])` |
| **消息 `String` → Base64** | `hmacSha256Base64(byte[], String)` | `hmacSha256Base64(String, String)` |

验证侧对称：

```java
verify(key, data, mac)                    // 字节 MAC
verifyBase64(key, data, macBase64)        // Base64 MAC
isEqual(expected, actual)                 // 两个已知 MAC 之间比较
```

### 字符串编码

`String` 一律按 **UTF-8** 转字节（`StandardCharsets.UTF_8`），不跟随平台默认编码。

这一点很重要：服务端（Linux，UTF-8）和客户端（Windows，GBK）如果不约定编码，同一个中文消息会算出不同的 MAC。

### 常量时间比较

`verify*` 和 `isEqual` 内部都走 `MessageDigest.isEqual`：

```java
// JDK 的 MessageDigest.isEqual 在长度相同时逐字节累加 XOR，
// 不提前返回，因此耗时与"第几个字节不同"无关
return MessageDigest.isEqual(expected, actual);
```

**绝对不要**在外面写 `mac.equals(expected)` 替代它。

### 使用示例

```java
// 给 HTTP 请求签名
String payload = method + path + timestamp + body;
String signature = HmacUtil.hmacSha256Base64(secret, payload);

// 服务端验证
boolean valid = HmacUtil.verifyBase64(secret, payload, receivedSignature);
```

```java
// 字节形态（二进制协议、文件校验）
byte[] key  = secretKey.getEncoded();
byte[] mac  = HmacUtil.hmacSha256(key, fileBytes);
boolean ok  = HmacUtil.verify(key, fileBytes, mac);
```

---

## TokenUtil

### 令牌结构

```text
Base64(subject) . Base64(random 9B) . Base64(relativeSecond 4B) . Base64(MAC 12B)
     ↑                  ↑                     ↑                      ↑
   主体              随机数                 时间戳              MAC 覆盖前三段
```

四段全部用 **Base64 URL-safe 无填充**（`-` `_` 代替 `+` `/`，去掉 `=`），可以直接放进 URL、Cookie、HTTP 头，不需要额外转义。

任意一段的任意一个字节被改动，MAC 就对不上，校验失败。

### 字段规格

| 字段 | 长度 | 说明 |
|---|---|---|
| `subject` | 变长 | 任意字符串，UTF-8 编码后 Base64 |
| `random` | 9 字节 | `SecureRandom`，72 位熵 |
| `timestamp` | 4 字节 | 相对基准的秒偏移 |
| `mac` | 12 字节 | HMAC-SHA256 截断，96 位 |

### 时间戳为什么是相对的

绝对秒级时间戳要 5 字节（4 字节 int 在 2106 年溢出）。减去固定基准后 4 字节够用一百多年：

```java
private static final long EPOCH_BASE_SECONDS = 1726000000L;  // 2024-09-11 前后

int relative = (int) (nowEpochSecond - EPOCH_BASE_SECONDS);
```

**代价**：这个常量不能改，一改所有已签发的令牌都失效。正式版发布后应当冻结。

### 密钥要求

```java
private static final int MIN_SECRET_BYTES = 16;
```

少于 16 字节直接抛异常。这不是"建议"，是硬性检查——8 字节密钥的 HMAC-SHA256 已经没有安全价值。

### 使用示例

```java
byte[] secret = loadSecret();   // 至少 16 字节，来源由应用决定

// 签发 5 分钟有效的令牌
String token = TokenUtil.create(secret, "user-10086");

// 校验并取回主体
Optional<String> subject = TokenUtil.verify(secret, token, 300);

if (subject.isEmpty()) {
    // token 无效、被篡改、或已过期
}
```

`verify` 返回 `Optional<String>` 而不是抛异常：令牌无效是**预期内的正常情况**（用户刷新页面、链接过期），不是程序错误。

### 无状态的含义

服务端不需要存储任何东西就能校验——所有信息都在令牌里，服务端只做"重算 MAC + 检查时效"。

这意味着：

- 水平扩容不需要共享会话存储
- 进程重启不影响已签发的令牌
- **但也意味着令牌无法主动吊销**（除非引入黑名单，那就不是无状态了）

如果业务需要"登出即失效"，`TokenUtil` 不是合适的工具，应该用带服务端状态的会话方案。

### 一次性令牌

9 字节随机数让同一主体在同一秒签发的令牌互不相同。如果需要一次性语义，可以在应用层记录已用令牌的 MAC（而不是令牌本身，避免存储膨胀）。
