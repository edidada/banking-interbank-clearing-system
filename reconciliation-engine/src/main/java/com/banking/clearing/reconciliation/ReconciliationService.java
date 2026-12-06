package com.banking.clearing.reconciliation;

import com.banking.clearing.common.money.Money;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按业务 reference 比对内部账务流水与外部清算流水。
 */
public final class ReconciliationService {

    public ReconciliationReport reconcile(String batchId, List<ReconciliationRecord> internal,
                                          List<ReconciliationRecord> external) {
        Map<String, ReconciliationRecord> internalByRef = index(batchId, "internal", internal);
        Map<String, ReconciliationRecord> externalByRef = index(batchId, "external", external);
        List<ReconciliationItem> items = new ArrayList<>();

        for (ReconciliationRecord internalRecord : internalByRef.values()) {
            ReconciliationRecord externalRecord = externalByRef.remove(internalRecord.reference());
            if (externalRecord == null) {
                items.add(new ReconciliationItem(internalRecord.reference(), internalRecord.amount(),
                        null, MatchStatus.MISSING_EXTERNAL));
            } else if (sameAmount(internalRecord.amount(), externalRecord.amount())) {
                items.add(new ReconciliationItem(internalRecord.reference(), internalRecord.amount(),
                        externalRecord.amount(), MatchStatus.MATCHED));
            } else {
                items.add(new ReconciliationItem(internalRecord.reference(), internalRecord.amount(),
                        externalRecord.amount(), MatchStatus.AMOUNT_MISMATCH));
            }
        }

        externalByRef.values().forEach(externalRecord -> items.add(new ReconciliationItem(
                externalRecord.reference(), null, externalRecord.amount(), MatchStatus.MISSING_INTERNAL)));

        items.sort((left, right) -> left.reference().compareTo(right.reference()));
        return new ReconciliationReport(batchId, items, Instant.now());
    }

    private Map<String, ReconciliationRecord> index(String batchId, String side,
                                                     List<ReconciliationRecord> records) {
        Map<String, ReconciliationRecord> indexed = new LinkedHashMap<>();
        for (ReconciliationRecord record : records) {
            if (indexed.putIfAbsent(record.reference(), record) != null) {
                throw new IllegalArgumentException(
                        "duplicate " + side + " reference in " + batchId + ": " + record.reference());
            }
        }
        return indexed;
    }

    private boolean sameAmount(Money left, Money right) {
        return left.currency().equals(right.currency()) && left.compareTo(right) == 0;
    }
}
