package com.banking.clearing.ledger;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;

/** 已落账的明细分录，用于对账和审计。 */
public record PostedEntry(TransactionId transactionId, AccountId accountId, Direction direction,
                          Money amount, String description, Instant postedAt) {
}
