package com.banking.clearing.common.id;

import java.util.Locale;

/** 银行机构标识，例如 ICBC、CCB。 */
public record BankId(String value) implements Comparable<BankId> {

    public BankId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("bank id must not be blank");
        }
        value = value.trim().toUpperCase(Locale.ROOT);
    }

    public static BankId of(String value) {
        return new BankId(value);
    }

    @Override
    public int compareTo(BankId other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
