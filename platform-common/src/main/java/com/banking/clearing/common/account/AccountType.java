package com.banking.clearing.common.account;

/**
 * 清算系统中使用的会计科目类型。
 */
public enum AccountType {

    CUSTOMER_DEPOSIT("客户存款", NormalBalance.CREDIT, false),
    CENTRAL_BANK_DUE_FROM("存放央行款项", NormalBalance.DEBIT, true),
    CENTRAL_BANK_SETTLEMENT("央行清算账户", NormalBalance.CREDIT, false),
    INTERBRANCH_DUE_FROM("行内往来-应收", NormalBalance.DEBIT, false),
    INTERBRANCH_DUE_TO("行内往来-应付", NormalBalance.CREDIT, false),
    CLEARING_SUSPENSE("清算待处理款项", NormalBalance.CREDIT, false),
    OPENING_EQUITY("期初权益", NormalBalance.CREDIT, true);

    private final String displayName;
    private final NormalBalance normalBalance;
    private final boolean overdraftAllowed;

    AccountType(String displayName, NormalBalance normalBalance, boolean overdraftAllowed) {
        this.displayName = displayName;
        this.normalBalance = normalBalance;
        this.overdraftAllowed = overdraftAllowed;
    }

    public String displayName() {
        return displayName;
    }

    public NormalBalance normalBalance() {
        return normalBalance;
    }

    public boolean overdraftAllowed() {
        return overdraftAllowed;
    }
}
