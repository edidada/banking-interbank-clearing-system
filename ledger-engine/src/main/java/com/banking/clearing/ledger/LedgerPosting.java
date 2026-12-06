package com.banking.clearing.ledger;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.money.Money;
import java.util.Objects;

/** 单条记账分录。 */
public record LedgerPosting(AccountId accountId, Direction direction, Money amount) {

    public LedgerPosting {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("posting amount must be positive: " + amount);
        }
    }

    public static LedgerPosting debit(AccountId accountId, Money amount) {
        return new LedgerPosting(accountId, Direction.DEBIT, amount);
    }

    public static LedgerPosting credit(AccountId accountId, Money amount) {
        return new LedgerPosting(accountId, Direction.CREDIT, amount);
    }
}
