package com.banking.clearing.reconciliation;

import com.banking.clearing.common.money.Money;

/** 单笔对账结果，缺失一方金额为 null。 */
public record ReconciliationItem(String reference, Money internalAmount,
                                 Money externalAmount, MatchStatus status) {
}
