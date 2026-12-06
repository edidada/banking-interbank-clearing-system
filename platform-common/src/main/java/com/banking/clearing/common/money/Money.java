package com.banking.clearing.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/**
 * 不可变金额值对象。
 *
 * <p>内部使用 {@link BigDecimal} 保存两位小数，禁止二进制浮点参与清算计算。
 * 货币代码使用 ISO-4217 三位大写代码，默认 CNY。</p>
 */
public final class Money implements Comparable<Money> {

    public static final String CNY = "CNY";
    public static final int SCALE = 2;

    private final BigDecimal amount;
    private final String currency;

    private Money(BigDecimal amount, String currency) {
        this.amount = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
        this.currency = currency;
    }

    public static Money of(String amount, String currency) {
        return of(new BigDecimal(amount), currency);
    }

    public static Money of(BigDecimal amount, String currency) {
        Objects.requireNonNull(amount, "amount");
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency must not be blank");
        }
        if (currency.length() != 3) {
            throw new IllegalArgumentException("currency must be a 3-letter ISO code: " + currency);
        }
        return new Money(amount, currency.toUpperCase(Locale.ROOT));
    }

    public static Money of(String amount) {
        return of(amount, CNY);
    }

    public static Money cny(String amount) {
        return of(amount, CNY);
    }

    public static Money zero(String currency) {
        return of(BigDecimal.ZERO, currency);
    }

    public static Money zeroCny() {
        return zero(CNY);
    }

    public Money add(Money other) {
        return of(amount.add(sameCurrency(other).amount), currency);
    }

    public Money subtract(Money other) {
        return of(amount.subtract(sameCurrency(other).amount), currency);
    }

    public Money negate() {
        return of(amount.negate(), currency);
    }

    public Money abs() {
        return amount.signum() < 0 ? negate() : this;
    }

    public Money multiply(long multiplier) {
        return of(amount.multiply(BigDecimal.valueOf(multiplier)), currency);
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public BigDecimal amount() {
        return amount;
    }

    public String currency() {
        return currency;
    }

    public Money min(Money other) {
        return compareTo(other) <= 0 ? this : other;
    }

    private Money sameCurrency(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                    "currency mismatch: " + currency + " vs " + other.currency);
        }
        return other;
    }

    @Override
    public int compareTo(Money other) {
        return amount.compareTo(sameCurrency(other).amount);
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof Money money)) {
            return false;
        }
        return amount.compareTo(money.amount) == 0 && currency.equals(money.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.stripTrailingZeros(), currency);
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + currency;
    }
}
