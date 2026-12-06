package com.banking.clearing.interbranch;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;

/** 支行间转账回执，包含内部往来账户信息。 */
public record InterBranchTransferReceipt(TransactionId transactionId, AccountId sourceAccount,
                                          AccountId targetAccount, BranchId sourceBranch,
                                          BranchId targetBranch, Money amount,
                                          AccountId sourceDueToAccount,
                                          AccountId targetDueFromAccount, Instant postedAt) {
}
