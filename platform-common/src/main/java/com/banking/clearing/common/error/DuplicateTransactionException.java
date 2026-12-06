package com.banking.clearing.common.error;

/** 重复提交的账务事务，幂等保护触发。 */
public class DuplicateTransactionException extends BusinessException {

    public DuplicateTransactionException(String message) {
        super(message);
    }
}
