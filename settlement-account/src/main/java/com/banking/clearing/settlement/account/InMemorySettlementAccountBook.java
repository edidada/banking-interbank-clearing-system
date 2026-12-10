package com.banking.clearing.settlement.account;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 内存清算账户账簿。
 *
 * <p>所有资金划拨在单个锁内完成，确保同一时点的账户余额一致。</p>
 */
public final class InMemorySettlementAccountBook implements SettlementAccountBook {

    private final Map<BankId, SettlementAccount> accounts = new LinkedHashMap<>();
    private final String currency;

    public InMemorySettlementAccountBook() {
        this(Money.CNY);
    }

    public InMemorySettlementAccountBook(String currency) {
        this.currency = currency;
    }

    @Override
    public synchronized SettlementAccount open(BankId bank, Money openingBalance) {
        if (accounts.containsKey(bank)) {
            throw new DuplicateTransactionException("settlement account already exists: " + bank);
        }
        if (!currency.equals(openingBalance.currency())) {
            throw new ValidationException("opening balance currency mismatch");
        }
        SettlementAccount account = new SettlementAccount(bank, currency);
        if (openingBalance.isPositive()) {
            account.credit(openingBalance);
        }
        accounts.put(bank, account);
        return account;
    }

    @Override
    public synchronized SettlementAccount open(BankId bank) {
        return open(bank, Money.zero(currency));
    }

    @Override
    public synchronized Optional<SettlementAccount> find(BankId bank) {
        return Optional.ofNullable(accounts.get(bank));
    }

    @Override
    public synchronized SettlementAccount require(BankId bank) {
        return find(bank).orElseThrow(() -> new NotFoundException("settlement account not found: " + bank));
    }

    @Override
    public synchronized Money available(BankId bank) {
        return require(bank).available();
    }

    @Override
    public synchronized Money balance(BankId bank) {
        return require(bank).balance();
    }

    @Override
    public synchronized List<SettlementAccount> accounts() {
        return List.copyOf(accounts.values());
    }

    @Override
    public synchronized void transfer(BankId from, BankId to, Money amount) {
        if (from.equals(to)) {
            throw new ValidationException("settlement transfer requires different banks");
        }
        SettlementAccount payer = require(from);
        SettlementAccount payee = require(to);
        if (!payer.currency().equals(amount.currency()) || !payee.currency().equals(amount.currency())) {
            throw new ValidationException("settlement currency mismatch");
        }
        payer.debit(amount);
        try {
            payee.credit(amount);
        } catch (RuntimeException exception) {
            payer.credit(amount);
            throw exception;
        }
    }

    @Override
    public synchronized void settleNetPositions(Map<BankId, Money> netPositions) {
        if (netPositions == null || netPositions.isEmpty()) {
            return;
        }
        BigDecimal total = netPositions.values().stream()
                .map(Money::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() != 0) {
            throw new ValidationException("net positions must sum to zero");
        }

        for (Map.Entry<BankId, Money> entry : netPositions.entrySet()) {
            Money amount = entry.getValue();
            if (!currency.equals(amount.currency())) {
                throw new ValidationException("settlement currency mismatch");
            }
            if (amount.isNegative()) {
                SettlementAccount payer = require(entry.getKey());
                if (payer.available().compareTo(amount.abs()) < 0) {
                    throw new InsufficientFundsException(
                            "insufficient liquidity for " + entry.getKey() + ": available "
                                    + payer.available() + ", required " + amount.abs());
                }
            }
        }

        netPositions.forEach((bank, amount) -> {
            SettlementAccount account = require(bank);
            if (amount.isNegative()) {
                account.debit(amount.abs());
            } else if (amount.isPositive()) {
                account.credit(amount);
            }
        });
    }

    @Override
    public String currency() {
        return currency;
    }
}