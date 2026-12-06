package com.banking.clearing.reconciliation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.money.Money;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReconciliationServiceTest {

    private final ReconciliationService service = new ReconciliationService();

    @Test
    void classifiesMatchedMissingAndAmountDifferences() {
        List<ReconciliationRecord> internal = List.of(
                record("P1", "100.00"),
                record("P2", "200.00"),
                record("P3", "300.00"));
        List<ReconciliationRecord> external = List.of(
                record("P1", "100.00"),
                record("P2", "250.00"),
                record("P4", "400.00"));

        ReconciliationReport report = service.reconcile("BATCH-1", internal, external);

        assertEquals(4, report.items().size());
        assertEquals(1, report.matchedCount());
        assertEquals(3, report.unmatchedCount());
        assertFalse(report.balanced());
        assertEquals(1, report.byStatus(MatchStatus.AMOUNT_MISMATCH).size());
        assertEquals(1, report.byStatus(MatchStatus.MISSING_EXTERNAL).size());
        assertEquals(1, report.byStatus(MatchStatus.MISSING_INTERNAL).size());
    }

    @Test
    void reportsBalancedWhenAllReferencesAndAmountsMatch() {
        ReconciliationReport report = service.reconcile("BATCH-2",
                List.of(record("P1", "100.00")),
                List.of(record("P1", "100.00")));

        assertTrue(report.balanced());
        assertEquals(1, report.matchedCount());
    }

    @Test
    void rejectsDuplicateReferences() {
        assertThrows(IllegalArgumentException.class, () -> service.reconcile("BATCH-3",
                List.of(record("P1", "1.00"), record("P1", "2.00")),
                List.of()));
    }

    private ReconciliationRecord record(String reference, String amount) {
        return new ReconciliationRecord(reference, Money.cny(amount));
    }
}
