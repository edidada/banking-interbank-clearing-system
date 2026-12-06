package com.banking.clearing.settlement;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;

/** 单笔资金划拨结算回执。 */
public record SettlementReceipt(String instructionId, String batchId, BankId debtorBank,
                                BankId creditorBank, Money amount, SettlementStatus status,
                                Instant settledAt) {
}
