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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link TokenUtil} 的签发与校验测试。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class TokenUtilTest {

    private static final byte[] SECRET =
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final long WINDOW = 30;

    @Test
    @DisplayName("签发后立即校验通过，并还原出主体")
    void createThenVerify() {
        String token = TokenUtil.create(SECRET, "order-service");
        Optional<String> subject = TokenUtil.verify(SECRET, token, WINDOW);

        assertTrue(subject.isPresent());
        assertEquals("order-service", subject.get());
    }

    @Test
    @DisplayName("两次签发得到不同令牌")
    void tokensAreUnique() {
        String first = TokenUtil.create(SECRET, "order-service");
        String second = TokenUtil.create(SECRET, "order-service");
        //noinspection SimplifiableAssertion
        assertFalse(first.equals(second), "随机数与时间戳相同也应该因为随机数不同而不同");
    }

    @Test
    @DisplayName("换一把密钥验不过")
    void wrongSecretRejected() {
        String token = TokenUtil.create(SECRET, "order-service");
        byte[] other = "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8);

        assertTrue(TokenUtil.verify(other, token, WINDOW).isEmpty());
    }

    @Test
    @DisplayName("篡改主体段验不过")
    void tamperedSubjectRejected() {
        String token = TokenUtil.create(SECRET, "order-service");
        String[] parts = token.split("\\.", -1);

        String forgedSubject = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("admin-service".getBytes(StandardCharsets.UTF_8));
        String forged = forgedSubject + "." + parts[1] + "." + parts[2] + "." + parts[3];

        assertTrue(TokenUtil.verify(SECRET, forged, WINDOW).isEmpty(),
                "主体参与 MAC 计算，改动后必然校验失败");
    }

    @Test
    @DisplayName("篡改 MAC 段验不过")
    void tamperedMacRejected() {
        String token = TokenUtil.create(SECRET, "order-service");
        String forged = token.substring(0, token.length() - 1)
                + (token.endsWith("A") ? "B" : "A");

        assertTrue(TokenUtil.verify(SECRET, forged, WINDOW).isEmpty());
    }

    @Test
    @DisplayName("令牌被截断验不过")
    void truncatedRejected() {
        String token = TokenUtil.create(SECRET, "order-service");
        assertTrue(TokenUtil.verify(SECRET, token.substring(0, token.length() - 5), WINDOW).isEmpty());
    }

    @Test
    @DisplayName("段数不对验不过")
    void malformedRejected() {
        assertTrue(TokenUtil.verify(SECRET, "only-one-part", WINDOW).isEmpty());
        assertTrue(TokenUtil.verify(SECRET, "a.b.c", WINDOW).isEmpty());
        assertTrue(TokenUtil.verify(SECRET, "a.b.c.d.e", WINDOW).isEmpty());
    }

    @Test
    @DisplayName("空白令牌验不过")
    void blankRejected() {
        assertTrue(TokenUtil.verify(SECRET, null, WINDOW).isEmpty());
        assertTrue(TokenUtil.verify(SECRET, "", WINDOW).isEmpty());
        assertTrue(TokenUtil.verify(SECRET, "   ", WINDOW).isEmpty());
    }

    @Test
    @DisplayName("超过时间窗验不过")
    void expiredRejected() throws InterruptedException {
        String token = TokenUtil.create(SECRET, "order-service");
        // 窗口 1 秒，等 2 秒后相对秒差 > 1
        Thread.sleep(2100);

        assertTrue(TokenUtil.verify(SECRET, token, 1).isEmpty());
        // 窗口放宽到 60 秒仍然有效，证明失效是时间导致的
        assertTrue(TokenUtil.verify(SECRET, token, 60).isPresent());
    }

    @Test
    @DisplayName("密钥不足 16 字节直接拒绝，不补齐")
    void shortSecretRejected() {
        byte[] shortSecret = "tooshort".getBytes(StandardCharsets.UTF_8);

        IllegalArgumentException create = assertThrows(IllegalArgumentException.class,
                () -> TokenUtil.create(shortSecret, "svc"));
        assertTrue(create.getMessage().contains("16"));

        assertThrows(IllegalArgumentException.class,
                () -> TokenUtil.verify(shortSecret, "a.b.c.d", WINDOW));
    }

    @Test
    @DisplayName("密钥为 null 抛出 NPE")
    void nullSecretRejected() {
        assertThrows(NullPointerException.class, () -> TokenUtil.create(null, "svc"));
    }

    @Test
    @DisplayName("主体为空白直接拒绝")
    void blankSubjectRejected() {
        assertThrows(IllegalArgumentException.class, () -> TokenUtil.create(SECRET, ""));
        assertThrows(IllegalArgumentException.class, () -> TokenUtil.create(SECRET, "  "));
        assertThrows(IllegalArgumentException.class, () -> TokenUtil.create(SECRET, null));
    }

    @Test
    @DisplayName("时间窗必须为正")
    void nonPositiveWindowRejected() {
        String token = TokenUtil.create(SECRET, "svc");
        assertThrows(IllegalArgumentException.class, () -> TokenUtil.verify(SECRET, token, 0));
        assertThrows(IllegalArgumentException.class, () -> TokenUtil.verify(SECRET, token, -1));
    }

    @Test
    @DisplayName("令牌长度稳定：四段，第三段 6 字符，第四段 16 字符")
    void tokenShape() {
        String token = TokenUtil.create(SECRET, "order-service");
        String[] parts = token.split("\\.", -1);

        assertEquals(4, parts.length);
        assertEquals(6, parts[2].length(), "4 字节时间戳 Base64 后为 6 字符");
        assertEquals(16, parts[3].length(), "12 字节 MAC Base64 后为 16 字符");
    }

    @Test
    @DisplayName("主体含点号不影响分段")
    void subjectWithDots() {
        // 主体先 Base64 再拼进令牌，Base64 的字母表里没有 '.'，所以不会破坏四段结构
        String token = TokenUtil.create(SECRET, "com.example.order-service");
        assertEquals(4, token.split("\\.").length);

        assertEquals("com.example.order-service",
                TokenUtil.verify(SECRET, token, WINDOW).orElseThrow());
    }

    @Test
    @DisplayName("中文主体能正确往返")
    void unicodeSubject() {
        String token = TokenUtil.create(SECRET, "订单服务");
        assertEquals("订单服务", TokenUtil.verify(SECRET, token, WINDOW).orElseThrow());
    }

    @Test
    @DisplayName("超长主体仍可往返，令牌长度随之增长")
    void longSubject() {
        String subject = "x".repeat(500);
        String token = TokenUtil.create(SECRET, subject);

        assertTrue(token.length() > 500);
        assertEquals(subject, TokenUtil.verify(SECRET, token, WINDOW).orElseThrow());
    }

    @Test
    @DisplayName("主体为 null 与空白同样处理：IllegalArgumentException")
    void nullSubject() {
        // StringUtils.isBlank(null) 为 true，所以走的是同一个分支，
        // 不是 NPE —— 对调用方来说「没给主体」和「给了空白」是同一件事
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TokenUtil.create(SECRET, null));
        assertTrue(ex.getMessage().contains("subject"));
    }

    @Test
    @DisplayName("伪造的 Base64 段返回 empty 而不是抛异常")
    void invalidBase64Segments() {
        assertTrue(TokenUtil.verify(SECRET, "!!!.@@@.###.$$$", WINDOW).isEmpty());
        assertTrue(TokenUtil.verify(SECRET, "a.b.c.d", WINDOW).isEmpty(),
                "各段长度不符合预期时应拒绝");
    }

    @Test
    @DisplayName("同一秒内多次签发的令牌互不相同")
    void sameSecondDifferentTokens() {
        String first = TokenUtil.create(SECRET, "svc");
        String second = TokenUtil.create(SECRET, "svc");

        assertNotEquals(first, second);
        // 但时间戳段（第三段）可能相同，靠随机数段（第二段）区分
        assertTrue(TokenUtil.verify(SECRET, first, WINDOW).isPresent());
        assertTrue(TokenUtil.verify(SECRET, second, WINDOW).isPresent());
    }

    @Test
    @DisplayName("令牌在窗口边界内有效")
    void withinWindow() {
        String token = TokenUtil.create(SECRET, "svc");
        // 刚签发，相对秒差为 0，任何正数窗口都应通过
        assertTrue(TokenUtil.verify(SECRET, token, 1).isPresent());
        assertTrue(TokenUtil.verify(SECRET, token, 3600).isPresent());
    }
}
