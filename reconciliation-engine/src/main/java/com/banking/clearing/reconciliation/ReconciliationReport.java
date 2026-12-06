package com.banking.clearing.reconciliation;

import java.time.Instant;
import java.util.List;

/** 对账报告。 */
public record ReconciliationReport(String batchId, List<ReconciliationItem> items, Instant reconciledAt) {

    public ReconciliationReport {
        items = List.copyOf(items);
    }

    public long matchedCount() {
        return items.stream().filter(item -> item.status() == MatchStatus.MATCHED).count();
    }

    public long unmatchedCount() {
        return items.size() - matchedCount();
    }

    public boolean balanced() {
        return unmatchedCount() == 0;
    }

    public List<ReconciliationItem> byStatus(MatchStatus status) {
        return items.stream().filter(item -> item.status() == status).toList();
    }
}
