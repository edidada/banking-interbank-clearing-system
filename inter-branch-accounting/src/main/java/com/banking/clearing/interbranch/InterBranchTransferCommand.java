package com.banking.clearing.interbranch;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.Objects;

/** 支行间内部转账指令。 */
public record InterBranchTransferCommand(TransactionId transactionId, AccountId sourceAccount,
                                         AccountId targetAccount, Money amount, String narrative) {

    public InterBranchTransferCommand {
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
            narrative = "inter-branch transfer";
        }
    }
}
