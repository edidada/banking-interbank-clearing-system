package com.banking.clearing.common.error;

/** 查询的账户、机构或交易不存在。 */
public class NotFoundException extends BusinessException {

    public NotFoundException(String message) {
        super(message);
    }
}
