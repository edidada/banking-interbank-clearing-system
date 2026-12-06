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
 * 中央银行存款准备金/清算账户账簿。
 *
 * <p>所有资金划拨在单个锁内完成，确保同一时点的账户余额一致。</p>
 */
public final class SettlementAccountBook {

    private final Map<BankId, SettlementAccount> accounts = new LinkedHashMap<>();
    private final String currency;

    public SettlementAccountBook() {
        this(Money.CNY);
    }

    public SettlementAccountBook(String currency) {
        this.currency = currency;
    }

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

    public synchronized SettlementAccount open(BankId bank) {
        return open(bank, Money.zero(currency));
    }

    public synchronized Optional<SettlementAccount> find(BankId bank) {
        return Optional.ofNullable(accounts.get(bank));
    }

    public synchronized SettlementAccount require(BankId bank) {
        return find(bank).orElseThrow(() -> new NotFoundException("settlement account not found: " + bank));
    }

    public synchronized Money available(BankId bank) {
        return require(bank).available();
    }

    public synchronized Money balance(BankId bank) {
        return require(bank).balance();
    }

    public synchronized List<SettlementAccount> accounts() {
        return List.copyOf(accounts.values());
    }

    /** RTGS 逐笔实时划拨。 */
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

    /**
     * DNS/多边净额批量结算：先整体校验所有净付行流动性，再统一记账。
     * 任意一家银行流动性不足时整批回滚。
     */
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

    public String currency() {
        return currency;
    }
}
