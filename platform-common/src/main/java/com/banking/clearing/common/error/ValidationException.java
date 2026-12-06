package com.banking.clearing.common.error;

/** 请求参数或业务规则校验失败。 */
public class ValidationException extends BusinessException {

    public ValidationException(String message) {
        super(message);
    }
}
