package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.config.CaptchaProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 图形验证码服务：AWT 本地渲染（无新依赖，Docker headless 可用）+ 进程内存储。
 *
 * <p>单机部署下进程内 Map 即准确：验证码条目由 /auth/** 的 IP 令牌桶限制生成频率，
 * 过期条目在每次 generate 时惰性清理；服务重启丢失可接受（爆破者需重来，
 * 失败计数同理由 Bucket4j IP 桶 + BCrypt 计算成本兜底）。
 *
 * <p>语义：验证码一次性使用（校验即删除，无论对错）；登录失败计数按
 * {@code username@ip} 组合维度，滑动窗口 {@code windowMinutes} 内累计。
 *
 * @author lyx-anning
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

  private static final char[] CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private static final int WIDTH = 120;
  private static final int HEIGHT = 40;
  private static final int LENGTH = 4;

  private final CaptchaProperties properties;

  /** captchaId -> 码文本 + 过期时间戳 */
  private final Map<String, CodeEntry> codes = new ConcurrentHashMap<>();
  /** "username@ip" -> 失败次数 + 窗口起点 */
  private final Map<String, FailEntry> failures = new ConcurrentHashMap<>();

  private record CodeEntry(String code, long expireAt) {
  }

  private record FailEntry(int count, long windowStart) {
  }

  /** 生成结果：id 随登录/注册请求回传，imageBase64 为 data URL 可直接作 img src */
  public record CaptchaImage(String captchaId, String imageBase64) {
  }

  /** 生成 4 位干扰码图片，注册进存储并返回。 */
  public CaptchaImage generate() {
    purgeExpired();
    StringBuilder text = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      text.append(CHARS[ThreadLocalRandom.current().nextInt(CHARS.length)]);
    }
    String id = UUID.randomUUID().toString().replace("-", "");
    codes.put(id, new CodeEntry(text.toString(),
            System.currentTimeMillis() + properties.getTtlSeconds() * 1000L));
    return new CaptchaImage(id, renderPng(text.toString()));
  }

  /** 校验并立即消费（一次性）；id 为空、过期、不匹配均返回 false。 */
  public boolean verify(String captchaId, String code) {
    if (captchaId == null || captchaId.isBlank() || code == null || code.isBlank()) {
      return false;
    }
    CodeEntry entry = codes.remove(captchaId);
    if (entry == null || entry.expireAt() < System.currentTimeMillis()) {
      return false;
    }
    return entry.code().equalsIgnoreCase(code.trim());
  }

  /** 该失败键是否已触发验证码要求。 */
  public boolean isRequired(String failKey) {
    if (!properties.isEnabled()) {
      return false;
    }
    FailEntry entry = failures.get(failKey);
    return entry != null && entry.count() >= properties.getThreshold();
  }

  /** 记一次失败（密码错误、验证码错误均计）。 */
  public void recordFailure(String failKey) {
    long now = System.currentTimeMillis();
    long windowMs = properties.getWindowMinutes() * 60_000L;
    failures.compute(failKey, (k, e) ->
            e == null || e.windowStart() + windowMs < now
                    ? new FailEntry(1, now)
                    : new FailEntry(e.count() + 1, e.windowStart()));
  }

  /** 登录成功即清零失败计数。 */
  public void clearFailures(String failKey) {
    failures.remove(failKey);
  }

  public boolean isEnabled() {
    return properties.isEnabled();
  }

  /** 失败计数键：用户名+IP 组合，防换 IP 绕过对单一账号的爆破。 */
  public static String failureKey(String username, String ip) {
    return (username == null ? "?" : username.toLowerCase()) + "@" + (ip == null ? "?" : ip);
  }

  private void purgeExpired() {
    long now = System.currentTimeMillis();
    long windowMs = properties.getWindowMinutes() * 60_000L;
    codes.values().removeIf(e -> e.expireAt() < now);
    failures.values().removeIf(e -> e.windowStart() + windowMs * 2 < now);
  }

  /** AWT 渲染干扰码 PNG：白底 + 噪声线/点 + 随机色旋转字符。 */
  private String renderPng(String text) {
    BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, WIDTH, HEIGHT);
    ThreadLocalRandom rnd = ThreadLocalRandom.current();
    for (int i = 0; i < 6; i++) {
      g.setColor(new Color(rnd.nextInt(150, 220), rnd.nextInt(150, 220), rnd.nextInt(150, 220)));
      g.drawLine(rnd.nextInt(WIDTH), rnd.nextInt(HEIGHT), rnd.nextInt(WIDTH), rnd.nextInt(HEIGHT));
    }
    for (int i = 0; i < 80; i++) {
      image.setRGB(rnd.nextInt(WIDTH), rnd.nextInt(HEIGHT), rnd.nextInt(0xFFFFFF));
    }
    for (int i = 0; i < text.length(); i++) {
      g.setColor(new Color(rnd.nextInt(120), rnd.nextInt(120), rnd.nextInt(120)));
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, rnd.nextInt(24, 31)));
      double angle = Math.toRadians(rnd.nextInt(-15, 16));
      int x = 12 + i * 26;
      int y = 30;
      g.rotate(angle, x, y);
      g.drawString(String.valueOf(text.charAt(i)), x, y);
      g.rotate(-angle, x, y);
    }
    g.dispose();
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    } catch (IOException e) {
      log.error("验证码渲染失败", e);
      throw new IllegalStateException("验证码渲染失败");
    }
  }
}
