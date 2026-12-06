package com.banking.clearing.reconciliation;

import com.banking.clearing.common.money.Money;
import java.util.Objects;

/** 对账流水，reference 为业务唯一键。 */
public record ReconciliationRecord(String reference, Money amount) {

    public ReconciliationRecord {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("reconciliation reference must not be blank");
        }
        Objects.requireNonNull(amount, "amount");
    }
}
