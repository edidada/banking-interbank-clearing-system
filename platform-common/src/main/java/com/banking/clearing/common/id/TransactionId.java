package com.banking.clearing.common.id;

/** 一次原子账务事务的幂等标识。 */
public record TransactionId(String value) implements Comparable<TransactionId> {

    public TransactionId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("transaction id must not be blank");
        }
        value = value.trim();
    }

    public static TransactionId of(String value) {
        return new TransactionId(value);
    }

    @Override
    public int compareTo(TransactionId other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
