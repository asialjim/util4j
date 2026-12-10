# util4j 架构

## 定位

`util4j` 是**工具库**，不是框架。它没有容器、没有生命周期、没有配置系统、没有 SPI 注册表。

所有能力都是静态方法：

```java
HmacUtil.hmacSha256Base64(key, data);
TokenUtil.create(secret, subject);
JacksonUtil.defaultInstance().toStr(bean);
```

这个形态是刻意的——工具库一旦引入状态，就会变成"需要初始化"的东西，进而需要知道初始化时机、线程安全、销毁，最终变成框架。`util4j` 明确停在这条线之前。

## 模块

```text
util4j/
└── util4j-core/
    └── com.asialjim.util4j/
        ├── crypto/
        │   ├── HmacUtil       HMAC-SHA256 计算 / 验证 / 比较
        │   └── TokenUtil      自包含短期凭证
        └── jackson/
            └── JacksonUtil    JSON 序列化，Jackson 2/3 双版本适配
```

单模块。没有 `util4j-spring`、没有 `util4j-boot-starter`——Spring 集成不是工具库的职责。

## 包职责

### `crypto`

两个类，都围绕"密码学原语的安全使用"。

`HmacUtil` 只做 HMAC-SHA256。没有 MD5、没有 SHA-1、没有"算法名作参数"的重载——算法固定写进方法名，用错编译器就会拦下。

`TokenUtil` 建立在 `HmacUtil` 之上，是**应用层原语**而非密码学原语：它定义了一个具体的令牌格式，包括字段布局、编码、时间基准、MAC 截断长度。

### `jackson`

`JacksonUtil` 解决的是"同一个项目里三个 `ObjectMapper` 行为不一致"的问题。

它是泛型的（`JacksonUtil<M extends ObjectMapper, B extends MapperBuilder<M, B>>`），因为 Jackson 2 和 Jackson 3 的 `ObjectMapper` 是不同的类，且 3.x 引入了 `MapperBuilder`。用泛型参数化可以在两个版本间共享大部分实现，而不需要维护两份代码或引入反射。

## 依赖

```text
util4j-core
├── jackson-databind      JSON
├── commons-lang3         StringUtils（仅少量使用）
└── slf4j-api             日志门面
```

**不依赖 Spring。** 工具库不应该假设宿主环境。

## 与其它项目的关系

`util4j` 不依赖工作区内的任何其他库，也不被它们依赖。

各项目之间的关系：

```text
standard4j   ← 基础标准（字典、异常、实体接口）
    ↑
    ├── cache4j
    ├── sensitive4j
    └── web4j

util4j       ← 独立，无工作区内依赖
demo4j       ← 依赖上述所有
```

`util4j` 保持独立是有意的：它是最底层、最无假设的工具，被任何东西依赖都不该带来额外约束。
