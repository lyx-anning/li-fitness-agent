package com.seldon.fitnessagent.common.exception;

import lombok.Getter;

/**
 * 业务异常，携带 {@link ErrorCode}，由全局异常处理统一转成 Result。
 *
 * @author lyx-anning
 */
@Getter
public class BizException extends RuntimeException {

    private final int code;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }
}
