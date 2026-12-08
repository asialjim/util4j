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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link HmacUtil} 的测试。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class HmacUtilTest {

    private static final byte[] KEY = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    @Test
    @DisplayName("相同输入得到相同 MAC")
    void deterministic() {
        byte[] first = HmacUtil.hmacSha256(KEY, "hello");
        byte[] second = HmacUtil.hmacSha256(KEY, "hello");
        assertArrayEquals(first, second);
    }

    @Test
    @DisplayName("不同密钥得到不同 MAC")
    void differentKey() {
        byte[] a = HmacUtil.hmacSha256(KEY, "hello");
        byte[] b = HmacUtil.hmacSha256("fedcba9876543210".getBytes(StandardCharsets.UTF_8), "hello");
        assertFalse(HmacUtil.isEqual(a, b));
    }

    @Test
    @DisplayName("不同数据得到不同 MAC")
    void differentData() {
        byte[] a = HmacUtil.hmacSha256(KEY, "hello");
        byte[] b = HmacUtil.hmacSha256(KEY, "hello!");
        assertFalse(HmacUtil.isEqual(a, b));
    }

    @Test
    @DisplayName("MAC 长度为 32 字节")
    void macLength() {
        assertEquals(32, HmacUtil.hmacSha256(KEY, "hello").length);
    }

    @Test
    @DisplayName("字符串重载与字节重载结果一致")
    void stringOverloadMatchesBytes() {
        byte[] fromString = HmacUtil.hmacSha256(KEY, "中文abc");
        byte[] fromBytes = HmacUtil.hmacSha256(KEY, "中文abc".getBytes(StandardCharsets.UTF_8));
        assertArrayEquals(fromString, fromBytes);
    }

    @Test
    @DisplayName("isEqual 任一侧为 null 返回 false")
    void isEqualWithNull() {
        byte[] mac = HmacUtil.hmacSha256(KEY, "hello");
        //noinspection ConstantValue
        assertFalse(HmacUtil.isEqual(null, mac));
        //noinspection ConstantValue
        assertFalse(HmacUtil.isEqual(mac, null));
        //noinspection ConstantValue
        assertFalse(HmacUtil.isEqual(null, null));
    }

    @Test
    @DisplayName("isEqual 长度不同返回 false")
    void isEqualDifferentLength() {
        byte[] full = HmacUtil.hmacSha256(KEY, "hello");
        byte[] shorter = new byte[16];
        System.arraycopy(full, 0, shorter, 0, 16);
        assertFalse(HmacUtil.isEqual(full, shorter));
    }

    @Test
    @DisplayName("isEqual 相同内容返回 true")
    void isEqualSame() {
        byte[] a = HmacUtil.hmacSha256(KEY, "hello");
        byte[] b = HmacUtil.hmacSha256(KEY, "hello");
        assertTrue(HmacUtil.isEqual(a, b));
    }

    @Test
    @DisplayName("参数为 null 抛出 NPE")
    void nullArgs() {
        // 显式 cast：hmacSha256 有 (byte[],String) 与 (String,String) 两个重载，
        // 字面量 null 会同时匹配，编译报“引用不明确”
        assertThrows(NullPointerException.class, () -> HmacUtil.hmacSha256((byte[]) null, "x"));
        assertThrows(NullPointerException.class, () -> HmacUtil.hmacSha256(KEY, (String) null));
        assertThrows(NullPointerException.class, () -> HmacUtil.hmacSha256((String) null, "x"));
    }

    // ==================== 验证 ====================

    @Test
    @DisplayName("verify 对正确 MAC 返回 true")
    void verifyCorrect() {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        byte[] mac = HmacUtil.hmacSha256(KEY, data);

        assertTrue(HmacUtil.verify(KEY, data, mac));
    }

    @Test
    @DisplayName("verify 对错误 MAC 返回 false")
    void verifyWrongMac() {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        byte[] mac = HmacUtil.hmacSha256(KEY, "other");

        assertFalse(HmacUtil.verify(KEY, data, mac));
    }

    @Test
    @DisplayName("verify 对错误密钥返回 false")
    void verifyWrongKey() {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        byte[] mac = HmacUtil.hmacSha256(KEY, data);
        byte[] otherKey = "fedcba9876543210".getBytes(StandardCharsets.UTF_8);

        assertFalse(HmacUtil.verify(otherKey, data, mac));
    }

    @Test
    @DisplayName("verify 对改动过的数据返回 false")
    void verifyTamperedData() {
        byte[] original = "amount=100".getBytes(StandardCharsets.UTF_8);
        byte[] mac = HmacUtil.hmacSha256(KEY, original);
        byte[] tampered = "amount=999".getBytes(StandardCharsets.UTF_8);

        assertTrue(HmacUtil.verify(KEY, original, mac));
        assertFalse(HmacUtil.verify(KEY, tampered, mac), "数据被改后 MAC 必须对不上");
    }

    @Test
    @DisplayName("verify 的字符串重载与字节重载一致")
    void verifyStringOverload() {
        byte[] mac = HmacUtil.hmacSha256(KEY, "中文abc");

        assertTrue(HmacUtil.verify(KEY, "中文abc", mac));
        assertFalse(HmacUtil.verify(KEY, "中文abd", mac));
    }

    @Test
    @DisplayName("verify: data 或 mac 为 null 返回 false，key 为 null 抛 NPE")
    void verifyNullHandling() {
        byte[] mac = HmacUtil.hmacSha256(KEY, "hello");

        assertFalse(HmacUtil.verify(KEY, (byte[]) null, mac));
        assertFalse(HmacUtil.verify(KEY, "hello", (byte[]) null));
        assertThrows(NullPointerException.class, () -> HmacUtil.verify((byte[]) null, "hello", mac));
    }

    @Test
    @DisplayName("verifyBase64 与 hmacSha256Base64 配套")
    void verifyBase64RoundTrip() {
        String mac = HmacUtil.hmacSha256Base64(KEY, "hello");

        assertTrue(HmacUtil.verifyBase64(KEY, "hello", mac));
        assertFalse(HmacUtil.verifyBase64(KEY, "hello!", mac));
    }

    @Test
    @DisplayName("verifyBase64 全字符串重载")
    void verifyBase64StringKey() {
        String key = "0123456789abcdef";
        String mac = HmacUtil.hmacSha256Base64(key, "payload");

        assertTrue(HmacUtil.verifyBase64(key, "payload", mac));
        assertFalse(HmacUtil.verifyBase64(key, "other", mac));
    }

    @Test
    @DisplayName("verifyBase64 对非法 Base64 返回 false 而不是抛异常")
    void verifyBase64InvalidInput() {
        assertFalse(HmacUtil.verifyBase64(KEY, "hello", "not-base64!!!"));
        assertFalse(HmacUtil.verifyBase64(KEY, "hello", ""));
        assertFalse(HmacUtil.verifyBase64(KEY, "hello", "   "));
        assertFalse(HmacUtil.verifyBase64(KEY, "hello", null));
    }

    @Test
    @DisplayName("verifyBase64 对截断的 MAC 返回 false")
    void verifyBase64Truncated() {
        String mac = HmacUtil.hmacSha256Base64(KEY, "hello");
        String truncated = mac.substring(0, mac.length() - 8);

        assertFalse(HmacUtil.verifyBase64(KEY, "hello", truncated),
                "长度不同的 MAC 不应通过（isEqual 会因长度不符返回 false）");
    }

    @Test
    @DisplayName("verifyBase64 的 byte[] 密钥 + String 数据组合")
    void verifyBase64ByteKey() {
        String mac = HmacUtil.hmacSha256Base64(KEY, "hello");
        assertTrue(HmacUtil.verifyBase64(KEY, "hello", mac));

        String macFromBytes = HmacUtil.hmacSha256Base64(KEY, "hello".getBytes(StandardCharsets.UTF_8));
        assertEquals(mac, macFromBytes);
        assertTrue(HmacUtil.verifyBase64(KEY, "hello".getBytes(StandardCharsets.UTF_8), mac));
    }

    @Test
    @DisplayName("hmacSha256Base64(String, byte[]) 与字节重载结果一致")
    void base64StringKeyBytesData() {
        String key = "0123456789abcdef";
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);

        String fromStringKey = HmacUtil.hmacSha256Base64(key, data);
        String fromBytesKey = HmacUtil.hmacSha256Base64(key.getBytes(StandardCharsets.UTF_8), data);

        assertEquals(fromStringKey, fromBytesKey);
    }

    @Test
    @DisplayName("字符串密钥与字节密钥等价")
    void stringKeyEqualsBytesKey() {
        String key = "0123456789abcdef";

        assertArrayEquals(
                HmacUtil.hmacSha256(key, "hello"),
                HmacUtil.hmacSha256(key.getBytes(StandardCharsets.UTF_8), "hello"));
        assertEquals(
                HmacUtil.hmacSha256Base64(key, "hello"),
                HmacUtil.hmacSha256Base64(key.getBytes(StandardCharsets.UTF_8), "hello"));
    }

    @Test
    @DisplayName("verifyBase64(String, byte[], String) 全组合")
    void verifyBase64StringKeyBytesData() {
        String key = "0123456789abcdef";
        byte[] data = "payload".getBytes(StandardCharsets.UTF_8);
        String mac = HmacUtil.hmacSha256Base64(key, data);

        assertTrue(HmacUtil.verifyBase64(key, data, mac));
        assertFalse(HmacUtil.verifyBase64(key, "other".getBytes(StandardCharsets.UTF_8), mac));
    }

    @Test
    @DisplayName("verify 与 verifyBase64 对同一数据一致")
    void verifyConsistentAcrossForms() {
        byte[] data = "consistent".getBytes(StandardCharsets.UTF_8);
        byte[] macBytes = HmacUtil.hmacSha256(KEY, data);
        String macBase64 = HmacUtil.hmacSha256Base64(KEY, data);

        assertTrue(HmacUtil.verify(KEY, data, macBytes));
        assertTrue(HmacUtil.verifyBase64(KEY, data, macBase64));
        assertTrue(HmacUtil.verify(KEY, data,
                java.util.Base64.getDecoder().decode(macBase64)));
    }

    @Test
    @DisplayName("Base64 输出为标准形态：44 字符且以 = 结尾")
    void base64Shape() {
        String mac = HmacUtil.hmacSha256Base64(KEY, "hello");
        assertEquals(44, mac.length(), "32 字节标准 Base64 含填充为 44 字符");
        assertTrue(mac.endsWith("="));
    }
}
