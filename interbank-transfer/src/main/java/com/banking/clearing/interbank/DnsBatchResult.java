package com.banking.clearing.interbank;

import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.settlement.SettlementBatchReceipt;
import java.time.Instant;
import java.util.List;

/** DNS 批次清分 + 结算结果。 */
public record DnsBatchResult(String batchId, ClearingResult clearingResult,
                             SettlementBatchReceipt settlementReceipt,
                             List<InterbankPaymentReceipt> paymentReceipts, Instant completedAt) {

    public DnsBatchResult {
        paymentReceipts = List.copyOf(paymentReceipts);
    }
}
