package com.banking.clearing.common.error;

/** 配置缺失、格式错误或读取失败。 */
public class ConfigurationException extends RuntimeException {

    public ConfigurationException(String message) {
        super(message);
    }

    public ConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}