package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import java.util.Objects;

/** 规范化排序后的银行对，用于双边轧差键。 */
public record BankPair(BankId first, BankId second) implements Comparable<BankPair> {

    public BankPair {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        if (first.equals(second)) {
            throw new IllegalArgumentException("bank pair requires two different banks");
        }
        if (first.compareTo(second) > 0) {
            BankId swap = first;
            first = second;
            second = swap;
        }
    }

    public static BankPair of(BankId a, BankId b) {
        return new BankPair(a, b);
    }

    @Override
    public int compareTo(BankPair other) {
        int firstComparison = first.compareTo(other.first);
        return firstComparison != 0 ? firstComparison : second.compareTo(other.second);
    }

    @Override
    public String toString() {
        return first + "/" + second;
    }
}
