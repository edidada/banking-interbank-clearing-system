package com.banking.clearing.settlement.account;

import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * 银行在中央银行的清算账户。
 *
 * <p>余额与冻结准备金分离，可用余额 = 余额 - 冻结金额。</p>
 */
public final class SettlementAccount {

    private final BankId bank;
    private final String currency;
    private BigDecimal balance = BigDecimal.ZERO;
    private BigDecimal reserved = BigDecimal.ZERO;

    public SettlementAccount(BankId bank, String currency) {
        this.bank = Objects.requireNonNull(bank, "bank");
        this.currency = Objects.requireNonNull(currency, "currency");
    }

    /** 从持久化数据重建账户。 */
    public static SettlementAccount restore(BankId bank, String currency, Money balance, Money reserved) {
        SettlementAccount account = new SettlementAccount(bank, currency);
        account.balance = balance.amount();
        account.reserved = reserved.amount();
        return account;
    }

    public BankId bank() {
        return bank;
    }

    public String currency() {
        return currency;
    }

    public synchronized Money balance() {
        return Money.of(balance, currency);
    }

    public synchronized Money reserved() {
        return Money.of(reserved, currency);
    }

    public synchronized Money available() {
        return Money.of(balance.subtract(reserved), currency);
    }

    public synchronized void reserve(Money amount) {
        requirePositive(amount);
        requireAvailable(amount);
        reserved = reserved.add(amount.amount());
    }

    public synchronized void release(Money amount) {
        requirePositive(amount);
        if (reserved.compareTo(amount.amount()) < 0) {
            throw new IllegalArgumentException("release exceeds reserved amount: " + amount);
        }
        reserved = reserved.subtract(amount.amount());
    }

    public synchronized void debit(Money amount) {
        requirePositive(amount);
        requireAvailable(amount);
        balance = balance.subtract(amount.amount());
    }

    public synchronized void credit(Money amount) {
        requirePositive(amount);
        balance = balance.add(amount.amount());
    }

    private void requirePositive(Money amount) {
        Objects.requireNonNull(amount, "amount");
        if (!currency.equals(amount.currency())) {
            throw new IllegalArgumentException("currency mismatch: " + currency + " vs " + amount.currency());
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive: " + amount);
        }
    }

    private void requireAvailable(Money amount) {
        if (available().compareTo(amount) < 0) {
            throw new InsufficientFundsException(
                    "insufficient settlement liquidity for " + bank + ": available "
                            + available() + ", required " + amount);
        }
    }
}
