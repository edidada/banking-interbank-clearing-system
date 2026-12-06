package com.banking.clearing.intrabank;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.Objects;

/** 行内转账指令。 */
public record TransferCommand(TransactionId transactionId, AccountId sourceAccount,
                              AccountId targetAccount, Money amount, String narrative) {

    public TransferCommand {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourceAccount, "sourceAccount");
        Objects.requireNonNull(targetAccount, "targetAccount");
        Objects.requireNonNull(amount, "amount");
        if (sourceAccount.equals(targetAccount)) {
            throw new IllegalArgumentException("source and target account must differ");
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("transfer amount must be positive");
        }
        if (narrative == null || narrative.isBlank()) {
            narrative = "intra-bank transfer";
        }
    }
}
