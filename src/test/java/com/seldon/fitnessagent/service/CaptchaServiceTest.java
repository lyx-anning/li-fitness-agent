package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.config.CaptchaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证码服务单测：生成/一次性消费/过期/失败计数渐进式触发。
 *
 * @author lyx-anning
 */
class CaptchaServiceTest {

    private CaptchaProperties properties;
    private CaptchaService captchaService;

    @BeforeEach
    void setUp() {
        properties = new CaptchaProperties();
        properties.setEnabled(true);
        properties.setThreshold(3);
        properties.setWindowMinutes(15);
        properties.setTtlSeconds(180);
        captchaService = new CaptchaService(properties);
    }

    @Test
    void generateReturnsIdAndPngDataUrl() {
        CaptchaService.CaptchaImage image = captchaService.generate();
        assertNotNull(image.captchaId());
        assertTrue(image.imageBase64().startsWith("data:image/png;base64,"));
        // 4 位码 + 干扰元素的 PNG 应有合理体积
        assertTrue(image.imageBase64().length() > 500);
    }

    @Test
    void verifySucceedsOnceAndConsumes() {
        CaptchaService.CaptchaImage image = captchaService.generate();
        String code = extractCode(image);
        assertTrue(captchaService.verify(image.captchaId(), code));
        // 一次性：同一 id 第二次必失败
        assertFalse(captchaService.verify(image.captchaId(), code));
    }

    @Test
    void wrongCodeOrBlankParamsFail() {
        CaptchaService.CaptchaImage image = captchaService.generate();
        assertFalse(captchaService.verify(image.captchaId(), "0000"));
        assertFalse(captchaService.verify(null, "ABCD"));
        assertFalse(captchaService.verify("no-such-id", "ABCD"));
        assertFalse(captchaService.verify(image.captchaId(), "  "));
    }

    @Test
    void expiredCodeFails() {
        properties.setTtlSeconds(-1); // 生成即过期
        CaptchaService.CaptchaImage image = captchaService.generate();
        assertFalse(captchaService.verify(image.captchaId(), extractCode(image)));
    }

    @Test
    void failureThresholdTriggersRequiredAndSuccessClears() {
        String key = CaptchaService.failureKey("Tom", "1.2.3.4");
        assertFalse(captchaService.isRequired(key));
        captchaService.recordFailure(key);
        captchaService.recordFailure(key);
        assertFalse(captchaService.isRequired(key), "未达阈值不应要求验证码");
        captchaService.recordFailure(key);
        assertTrue(captchaService.isRequired(key), "达到阈值应要求验证码");
        captchaService.clearFailures(key);
        assertFalse(captchaService.isRequired(key), "成功登录后应清零");
    }

    @Test
    void disabledNeverRequires() {
        properties.setEnabled(false);
        String key = CaptchaService.failureKey("tom", "1.2.3.4");
        for (int i = 0; i < 10; i++) {
            captchaService.recordFailure(key);
        }
        assertFalse(captchaService.isRequired(key));
    }

    /** 从服务内部状态取码不可行（私有），这里用大小写不敏感特性 + 字符集反推不可靠，改为直接读日志不可行——测试用反射取 codes。 */
    private String extractCode(CaptchaService.CaptchaImage image) {
        try {
            var codesField = CaptchaService.class.getDeclaredField("codes");
            codesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var map = (java.util.Map<String, Object>) codesField.get(captchaService);
            Object entry = map.get(image.captchaId());
            var codeMethod = entry.getClass().getDeclaredMethod("code");
            codeMethod.setAccessible(true);
            return (String) codeMethod.invoke(entry);
        } catch (Exception e) {
            throw new IllegalStateException("无法提取测试用验证码", e);
        }
    }
}
