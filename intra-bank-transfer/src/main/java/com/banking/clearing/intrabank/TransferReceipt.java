package com.banking.clearing.intrabank;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;

/** 行内转账回执。 */
public record TransferReceipt(TransactionId transactionId, AccountId sourceAccount,
                              AccountId targetAccount, Money amount, Money sourceBalance,
                              Money targetBalance, Instant postedAt) {
}
