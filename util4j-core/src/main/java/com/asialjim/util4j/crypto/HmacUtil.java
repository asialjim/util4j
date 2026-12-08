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
package com.asialjim.util4j.crypto;

import org.apache.commons.lang3.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Objects;

/**
 * HMAC 计算、验证与比较。
 *
 * <p>三组能力：
 * <ul>
 *   <li>{@code hmacSha256*}：算出 MAC，字节或 Base64 形态</li>
 *   <li>{@code verify*}：用密钥重新计算再比对，一步到位</li>
 *   <li>{@link #isEqual}：单纯比较两个已知 MAC</li>
 * </ul>
 *
 * <p><b>为什么要有 {@code verify*} 而不是让调用方自己算完再比</b>：自己比就会
 * 自然地写成 {@code Arrays.equals} 或 {@code mac.equals(other)}，两者在第一个不同
 * 字节就返回，攻击者能通过响应时间逐字节试探出正确 MAC。{@code verify*} 内部走
 * {@link MessageDigest#isEqual} 的常量时间比较，把这个坑堵死在库里。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class HmacUtil {

    /**
     * 算法名。
     */
    public static final String ALGORITHM = "HmacSHA256";

    private HmacUtil() {
    }

    // ==================== 计算 ====================

    /**
     * 计算 HMAC-SHA256。
     *
     * @param key  密钥，不能为空
     * @param data 待签名数据，不能为 {@code null}
     * @return 32 字节的 MAC
     */
    public static byte[] hmacSha256(byte[] key, byte[] data) {
        Objects.requireNonNull(key, "key 不能为空");
        Objects.requireNonNull(data, "data 不能为空");

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            return mac.doFinal(data);
        } catch (Exception e) {
            // HmacSHA256 是 JDK 必需算法，key 也已校验，走到这里说明环境异常
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }

    /**
     * 计算 HMAC-SHA256，字符串按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return 32 字节的 MAC
     */
    public static byte[] hmacSha256(byte[] key, String data) {
        Objects.requireNonNull(data, "data 不能为空");
        return hmacSha256(key, data.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 计算 HMAC-SHA256，密钥与数据都按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return 32 字节的 MAC
     */
    public static byte[] hmacSha256(String key, String data) {
        Objects.requireNonNull(key, "key 不能为空");
        Objects.requireNonNull(data, "data 不能为空");
        return hmacSha256(key.getBytes(StandardCharsets.UTF_8), data.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 计算 HMAC-SHA256 并输出标准 Base64。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return Base64 编码的 MAC（44 字符，含末尾填充）
     */
    public static String hmacSha256Base64(byte[] key, byte[] data) {
        return Base64.getEncoder().encodeToString(hmacSha256(key, data));
    }

    /**
     * 计算 HMAC-SHA256 并输出标准 Base64，数据按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return Base64 编码的 MAC
     */
    public static String hmacSha256Base64(byte[] key, String data) {
        return Base64.getEncoder().encodeToString(hmacSha256(key, data));
    }

    /**
     * 计算 HMAC-SHA256 并输出标准 Base64，密钥与数据都按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return Base64 编码的 MAC
     */
    public static String hmacSha256Base64(String key, String data) {
        return Base64.getEncoder().encodeToString(hmacSha256(key, data));
    }

    /**
     * 计算 HMAC-SHA256 并输出标准 Base64，密钥按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待签名数据
     * @return Base64 编码的 MAC
     */
    public static String hmacSha256Base64(String key, byte[] data) {
        return Base64.getEncoder().encodeToString(hmacSha256(key.getBytes(StandardCharsets.UTF_8), data));
    }

    // ==================== 验证 ====================

    /**
     * 验证 HMAC。
     *
     * <p>用密钥重新计算 {@code data} 的 MAC，再与 {@code mac} 做常量时间比较。
     *
     * <p><b>参数缺失的处理</b>：{@code key} 为 {@code null} 说明配置有问题，直接抛
     * {@link NullPointerException} 暴露出来；{@code data} 或 {@code mac} 为 {@code null}
     * 属于"输入不完整"，就是验证不通过，返回 {@code false} 而不是抛异常——
     * 校验路径上抛异常会逼着每个调用点写 try-catch。
     *
     * @param key  密钥
     * @param data 待验证数据
     * @param mac  声称的 MAC
     * @return 是否匹配
     */
    public static boolean verify(byte[] key, byte[] data, byte[] mac) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null || mac == null)
            return false;
        return isEqual(hmacSha256(key, data), mac);
    }

    /**
     * 验证 HMAC，数据按 UTF-8 编码。
     *
     * @param key  密钥
     * @param data 待验证数据
     * @param mac  声称的 MAC
     * @return 是否匹配
     */
    public static boolean verify(byte[] key, String data, byte[] mac) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null || mac == null)
            return false;
        return isEqual(hmacSha256(key, data), mac);
    }

    /**
     * 验证 Base64 形态的 HMAC。
     *
     * <p>{@code macBase64} 不是合法 Base64 时返回 {@code false}——外部传来的
     * 签名串本来就是不可信输入，解码失败和签名不对是同一件事。
     *
     * @param key       密钥
     * @param data      待验证数据
     * @param macBase64 声称的 MAC，标准 Base64
     * @return 是否匹配
     */
    public static boolean verifyBase64(byte[] key, byte[] data, String macBase64) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null)
            return false;

        byte[] mac = decodeOrNull(macBase64);
        if (mac == null)
            return false;
        return isEqual(hmacSha256(key, data), mac);
    }

    /**
     * 验证 Base64 形态的 HMAC，数据按 UTF-8 编码。
     *
     * @param key       密钥
     * @param data      待验证数据
     * @param macBase64 声称的 MAC，标准 Base64
     * @return 是否匹配
     */
    public static boolean verifyBase64(byte[] key, String data, String macBase64) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null)
            return false;

        byte[] mac = decodeOrNull(macBase64);
        if (mac == null)
            return false;
        return isEqual(hmacSha256(key, data), mac);
    }

    /**
     * 验证 Base64 形态的 HMAC，密钥与数据都按 UTF-8 编码。
     *
     * @param key       密钥
     * @param data      待验证数据
     * @param macBase64 声称的 MAC，标准 Base64
     * @return 是否匹配
     */
    public static boolean verifyBase64(String key, String data, String macBase64) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null)
            return false;

        byte[] mac = decodeOrNull(macBase64);
        if (mac == null)
            return false;
        return isEqual(hmacSha256(key, data), mac);
    }

    /**
     * 验证 Base64 形态的 HMAC，密钥按 UTF-8 编码。
     *
     * @param key       密钥
     * @param data      待验证数据
     * @param macBase64 声称的 MAC，标准 Base64
     * @return 是否匹配
     */
    public static boolean verifyBase64(String key, byte[] data, String macBase64) {
        Objects.requireNonNull(key, "key 不能为空");
        if (data == null)
            return false;

        byte[] mac = decodeOrNull(macBase64);
        if (mac == null)
            return false;
        return isEqual(hmacSha256(key.getBytes(StandardCharsets.UTF_8), data), mac);
    }

    // ==================== 比较 ====================

    /**
     * 常量时间比较两个 MAC。
     *
     * <p>{@link MessageDigest#isEqual} 的耗时只与长度有关，与内容无关，
     * 因此不会因为"前几个字节对上了"而泄露信息。
     *
     * <p>与 {@code verify*} 的分工：这个方法比较的是<b>两个已经算好的 MAC</b>，
     * 不知道密钥；{@code verify*} 则是"用密钥重算一遍再比"，是校验场景的入口。
     *
     * @param expected 期望值
     * @param actual   实际值
     * @return 是否相同
     */
    public static boolean isEqual(byte[] expected, byte[] actual) {
        if (expected == null || actual == null)
            return false;
        return MessageDigest.isEqual(expected, actual);
    }

    /**
     * 解 Base64，失败返回 {@code null}。
     *
     * @param text Base64 文本
     * @return 字节数组，非法输入为 {@code null}
     */
    private static byte[] decodeOrNull(String text) {
        if (StringUtils.isBlank(text))
            return null;
        try {
            return Base64.getDecoder().decode(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
