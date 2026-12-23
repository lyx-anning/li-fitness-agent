package com.seldon.fitnessagent.app;

import com.seldon.fitnessagent.common.UserContext;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * @author lyx-anning
 */
@SpringBootTest
@ActiveProfiles("local")
class FitCoachTest {

    @Resource
    private FitCoach fitCoach;

    @Test
    void doChat() {
        Long userID = UserContext.userId();
        fitCoach.doChat("你好，我想开始健身，目标是减脂", null,getUserId());
    }


    private Long getUserId() {
        return 32L;
    }
}
