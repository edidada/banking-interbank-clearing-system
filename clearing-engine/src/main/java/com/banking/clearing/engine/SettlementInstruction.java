package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.time.LocalDate;

/** 轧差后生成的最终资金划拨指令。 */
public record SettlementInstruction(String id, BankId debtorBank, BankId creditorBank,
                                    Money amount, String batchId, LocalDate valueDate) {

    public SettlementInstruction {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("settlement instruction id must not be blank");
        }
        if (debtorBank == null || creditorBank == null || debtorBank.equals(creditorBank)) {
            throw new IllegalArgumentException("settlement instruction requires two different banks");
        }
        if (amount == null || !amount.isPositive()) {
            throw new IllegalArgumentException("settlement amount must be positive");
        }
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("batch id must not be blank");
        }
        if (valueDate == null) {
            throw new IllegalArgumentException("value date is required");
        }
    }
}
