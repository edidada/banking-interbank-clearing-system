package com.banking.clearing.settlement;

import com.banking.clearing.common.money.Money;
import java.time.Instant;
import java.util.List;

/** 批量结算回执。 */
public record SettlementBatchReceipt(String batchId, int instructionCount, int transferCount,
                                     Money totalSettledAmount,
                                     List<SettlementReceipt> receipts, Instant settledAt) {

    public SettlementBatchReceipt {
        receipts = List.copyOf(receipts);
    }
}
