package com.banking.clearing.ledger;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.account.NormalBalance;
import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * 复式记账账户。
 *
 * <p>余额根据科目的正常余额方向计算：借方科目余额 = 借方累计 - 贷方累计，
 * 贷方科目余额 = 贷方累计 - 借方累计。</p>
 */
public final class LedgerAccount {

    private final AccountId id;
    private final String name;
    private final AccountType type;
    private final BankId bank;
    private final BranchId branch;
    private final String currency;
    private final Instant openedAt;

    private BigDecimal debitTotal = BigDecimal.ZERO;
    private BigDecimal creditTotal = BigDecimal.ZERO;

    public LedgerAccount(AccountId id, String name, AccountType type, BankId bank,
                         BranchId branch, String currency, Instant openedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.type = Objects.requireNonNull(type, "type");
        this.bank = Objects.requireNonNull(bank, "bank");
        this.branch = Objects.requireNonNull(branch, "branch");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.openedAt = Objects.requireNonNull(openedAt, "openedAt");
    }

    public AccountId id() {
        return id;
    }

    /** 从持久化数据重建账户，跳过余额校验（数据在写入时已校验）。 */
    public static LedgerAccount restore(AccountId id, String name, AccountType type, BankId bank,
                                        BranchId branch, String currency, Instant openedAt,
                                        Money debitTotal, Money creditTotal) {
        LedgerAccount account = new LedgerAccount(id, name, type, bank, branch, currency, openedAt);
        account.debitTotal = debitTotal.amount();
        account.creditTotal = creditTotal.amount();
        return account;
    }

    public String name() {
        return name;
    }

    public AccountType type() {
        return type;
    }

    public BankId bank() {
        return bank;
    }

    public BranchId branch() {
        return branch;
    }

    public String currency() {
        return currency;
    }

    public Instant openedAt() {
        return openedAt;
    }

    public synchronized Money debitTotal() {
        return Money.of(debitTotal, currency);
    }

    public synchronized Money creditTotal() {
        return Money.of(creditTotal, currency);
    }

    public synchronized Money balance() {
        BigDecimal raw = type.normalBalance() == NormalBalance.DEBIT
                ? debitTotal.subtract(creditTotal)
                : creditTotal.subtract(debitTotal);
        return Money.of(raw, currency);
    }

    /** 将一笔分录折算为对正常余额的带符号影响。 */
    public Money signedDelta(Direction direction, Money amount) {
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(amount, "amount");
        requireCurrency(amount);
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("posting amount must be positive: " + amount);
        }
        boolean increases = (direction == Direction.DEBIT)
                == (type.normalBalance() == NormalBalance.DEBIT);
        return increases ? amount : amount.negate();
    }

    public void validateBalance(Money projectedBalance) {
        requireCurrency(projectedBalance);
        if (projectedBalance.isNegative() && !type.overdraftAllowed()) {
            throw new InsufficientFundsException(
                    "insufficient funds on " + id + " (" + type.displayName()
                            + "), projected balance " + projectedBalance);
        }
    }

    synchronized void apply(Direction direction, Money amount) {
        Money projected = balance().add(signedDelta(direction, amount));
        validateBalance(projected);
        if (direction == Direction.DEBIT) {
            debitTotal = debitTotal.add(amount.amount());
        } else {
            creditTotal = creditTotal.add(amount.amount());
        }
    }

    private void requireCurrency(Money amount) {
        if (!currency.equals(amount.currency())) {
            throw new IllegalArgumentException(
                    "account " + id + " uses " + currency + " but posting uses " + amount.currency());
        }
    }
}
