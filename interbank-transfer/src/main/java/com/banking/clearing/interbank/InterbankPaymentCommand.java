package com.banking.clearing.interbank;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 跨行支付指令。
 *
 * @param valueDate 起息日
 * @param batchId   DNS 批次号；RTGS 场景仅作参考
 */
public record InterbankPaymentCommand(TransactionId transactionId, AccountId sourceAccount,
                                      AccountId targetAccount, Money amount, String reference,
                                      LocalDate valueDate, String batchId) {

    public InterbankPaymentCommand {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourceAccount, "sourceAccount");
        Objects.requireNonNull(targetAccount, "targetAccount");
        Objects.requireNonNull(amount, "amount");
        if (sourceAccount.equals(targetAccount)) {
            throw new IllegalArgumentException("source and target account must differ");
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("payment amount must be positive");
        }
        if (valueDate == null) {
            valueDate = LocalDate.now();
        }
        if (reference == null || reference.isBlank()) {
            reference = transactionId.value();
        }
        if (batchId == null || batchId.isBlank()) {
            batchId = "BATCH-" + valueDate;
        }
    }

    public static InterbankPaymentCommand of(TransactionId transactionId, AccountId sourceAccount,
                                             AccountId targetAccount, Money amount) {
        return new InterbankPaymentCommand(transactionId, sourceAccount, targetAccount, amount,
                transactionId.value(), LocalDate.now(), "BATCH-" + LocalDate.now());
    }
}
