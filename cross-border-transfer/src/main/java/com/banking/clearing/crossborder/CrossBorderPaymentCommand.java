package com.banking.clearing.crossborder;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.Objects;

/** 跨境支付指令。 */
public record CrossBorderPaymentCommand(TransactionId transactionId, BankId sourceBank,
                                        BankId targetBank, Money amount, String targetBic,
                                        String countryCode, String reference) {

    public CrossBorderPaymentCommand {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourceBank, "sourceBank");
        Objects.requireNonNull(targetBank, "targetBank");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("cross-border amount must be positive");
        }
        if (reference == null || reference.isBlank()) {
            reference = transactionId.value();
        }
    }
}
