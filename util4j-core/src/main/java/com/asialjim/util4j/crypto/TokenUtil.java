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

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;

/**
 * 短期凭证的签发与校验。
 *
 * <p>凭证是<b>自包含</b>的：主体、随机数、签发时间、MAC 都在令牌里，
 * 服务端不需要存储任何会话状态。校验时重算 MAC 并检查时效即可。
 *
 * <p><b>令牌结构</b>（四段，用 {@code .} 分隔，段内容都是 Base64 URL-safe 无填充）：
 * <pre>
 *   Base64(subject) . Base64(random 9B) . Base64(relativeSecond 4B) . Base64(MAC 12B)
 * </pre>
 *
 * <p>MAC 覆盖前三段，因此主体、随机数、时间戳任一被改动都会导致校验失败。
 *
 * <p><b>密钥不由本类管理</b>：{@code secret} 一律由调用方传入。
 * 工具库不读环境变量、不读配置文件、不生成密钥、也不提供默认值——
 * 密钥从哪来是应用层的决定，库只负责算法。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class TokenUtil {

    private static final SecureRandom RND = new SecureRandom();

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    /**
     * 相对时间基准（2024-09-11 00:00:00 UTC 附近的秒级时间戳）。
     *
     * <p>把绝对秒数换成相对基准的偏移，4 字节足够用一百多年，
     * 令牌因此比直接放 8 字节时间戳短。
     */
    private static final long EPOCH_BASE_SECONDS = 1726000000L;

    /**
     * 随机数长度（字节）。
     */
    private static final int RANDOM_BYTES = 9;

    /**
     * 时间戳长度（字节）。
     */
    private static final int TIME_BYTES = 4;

    /**
     * MAC 截断长度（字节）。
     */
    private static final int MAC_BYTES = 12;

    /**
     * 密钥最小长度（字节）。
     */
    private static final int MIN_SECRET_BYTES = 16;

    private TokenUtil() {
    }

    /**
     * 签发令牌。
     *
     * @param secret  密钥，至少 16 字节
     * @param subject 主体标识（如服务名、用户编号），不能为空白
     * @return 令牌
     */
    public static String create(byte[] secret, String subject) {
        checkSecret(secret);
        if (StringUtils.isBlank(subject))
            throw new IllegalArgumentException("subject 不能为空白");

        byte[] random = new byte[RANDOM_BYTES];
        RND.nextBytes(random);

        long relativeSecond = relativeSeconds();
        byte[] time = new byte[TIME_BYTES];
        for (int i = TIME_BYTES - 1; i >= 0; i--) {
            time[i] = (byte) (relativeSecond & 0xFF);
            relativeSecond >>>= 8;
        }

        String payload = ENCODER.encodeToString(subject.getBytes(StandardCharsets.UTF_8))
                + "." + ENCODER.encodeToString(random)
                + "." + ENCODER.encodeToString(time);

        return payload + "." + ENCODER.encodeToString(mac(secret, payload));
    }

    /**
     * 校验令牌。
     *
     * <p>四步，任一不通过即返回 {@link Optional#empty()}：
     * <ol>
     *   <li>结构完整且各段可解码</li>
     *   <li>签发时间在 {@code maxAgeSeconds} 之内（双向，容忍时钟漂移）</li>
     *   <li>MAC 重算一致（常量时间比较）</li>
     * </ol>
     *
     * @param secret        密钥，至少 16 字节
     * @param token         待校验令牌
     * @param maxAgeSeconds 最大有效期（秒），必须为正
     * @return 校验通过时返回主体；否则 {@code empty}
     */
    public static Optional<String> verify(byte[] secret, String token, long maxAgeSeconds) {
        checkSecret(secret);
        if (maxAgeSeconds <= 0)
            throw new IllegalArgumentException("maxAgeSeconds 必须为正，实际 " + maxAgeSeconds);
        if (StringUtils.isBlank(token))
            return Optional.empty();

        String[] parts = StringUtils.splitPreserveAllTokens(token, '.');
        if (parts == null || parts.length != 4)
            return Optional.empty();

        byte[] time;
        byte[] actualMac;
        byte[] subject;
        try {
            subject = DECODER.decode(parts[0]);
            DECODER.decode(parts[1]);
            time = DECODER.decode(parts[2]);
            actualMac = DECODER.decode(parts[3]);
        } catch (IllegalArgumentException e) {
            // Base64 非法，说明不是本类签发的令牌
            return Optional.empty();
        }

        if (time.length != TIME_BYTES || actualMac.length != MAC_BYTES)
            return Optional.empty();

        // 时间窗：双向比较，容忍服务间时钟漂移
        long sent = toLong(time);
        long now = relativeSeconds();
        if (Math.abs(now - sent) > maxAgeSeconds)
            return Optional.empty();

        // MAC 覆盖前三段，主体与时间戳被改动都会露馅
        String payload = parts[0] + "." + parts[1] + "." + parts[2];
        if (!HmacUtil.isEqual(mac(secret, payload), actualMac))
            return Optional.empty();

        return Optional.of(new String(subject, StandardCharsets.UTF_8));
    }

    /**
     * 当前相对秒数。
     */
    private static long relativeSeconds() {
        return System.currentTimeMillis() / 1000L - EPOCH_BASE_SECONDS;
    }

    /**
     * 大端四字节转 long。
     */
    private static long toLong(byte[] bytes) {
        long value = 0;
        for (byte b : bytes)
            value = (value << 8) | (b & 0xFF);
        return value;
    }

    /**
     * 取 MAC 前 {@link #MAC_BYTES} 字节。
     *
     * <p>截断到 96 位：伪造成功概率约 2^-96，对短期凭证足够；
     * 令牌也能短 8 个字符。
     */
    private static byte[] mac(byte[] secret, String payload) {
        byte[] full = HmacUtil.hmacSha256(secret, payload);
        return Arrays.copyOf(full, MAC_BYTES);
    }

    /**
     * 校验密钥长度。
     *
     * <p>不补齐、不截断：短密钥直接拒绝。悄悄补齐会让人误以为配好了，
     * 实际熵远低于预期。
     */
    private static void checkSecret(byte[] secret) {
        Objects.requireNonNull(secret, "secret 不能为空");
        if (secret.length < MIN_SECRET_BYTES)
            throw new IllegalArgumentException(
                    "密钥至少 " + MIN_SECRET_BYTES + " 字节（128 bit），实际 " + secret.length + " 字节");
    }
}
