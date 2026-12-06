package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 一条待清分的跨行支付指令。
 *
 * @param id       支付指令唯一编号，用于清分幂等
 * @param debtorBank 付款行
 * @param creditorBank 收款行
 * @param valueDate 起息日
 */
public record ClearingInstruction(String id, BankId debtorBank, BankId creditorBank,
                                  Money amount, String reference, LocalDate valueDate) {

    public ClearingInstruction {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("clearing instruction id must not be blank");
        }
        Objects.requireNonNull(debtorBank, "debtorBank");
        Objects.requireNonNull(creditorBank, "creditorBank");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(valueDate, "valueDate");
        if (debtorBank.equals(creditorBank)) {
            throw new IllegalArgumentException("debtor and creditor bank must differ: " + debtorBank);
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("clearing amount must be positive");
        }
        if (reference == null || reference.isBlank()) {
            reference = id;
        }
    }
}
