package com.banking.clearing.common.id;

/** 银行分支机构标识。 */
public record BranchId(String value) implements Comparable<BranchId> {

    public BranchId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("branch id must not be blank");
        }
        value = value.trim();
    }

    public static BranchId of(String value) {
        return new BranchId(value);
    }

    @Override
    public int compareTo(BranchId other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
