package com.banking.clearing.common.error;

/** 账户余额不足，无法完成记账或结算。 */
public class InsufficientFundsException extends BusinessException {

    public InsufficientFundsException(String message) {
        super(message);
    }
}
