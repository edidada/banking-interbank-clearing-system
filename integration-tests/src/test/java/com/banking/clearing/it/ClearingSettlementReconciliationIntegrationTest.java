package com.banking.clearing.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.reconciliation.MatchStatus;
import com.banking.clearing.reconciliation.ReconciliationRecord;
import com.banking.clearing.reconciliation.ReconciliationReport;
import com.banking.clearing.settlement.SettlementBatchReceipt;
import com.banking.clearing.simulator.SimulationContext;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClearingSettlementReconciliationIntegrationTest {

    private static final LocalDate VALUE_DATE = LocalDate.of(2026, 12, 6);
    private static final BankId ICBC = BankId.of("ICBC");
    private static final BankId CCB = BankId.of("CCB");
    private static final BankId BOC = BankId.of("BOC");

    @Test
    void clearsNinePaymentsIntoTwoTransfersThenSettlesAndReconciles() {
        SimulationContext context = SimulationContext.create();

        List<ClearingInstruction> instructions = List.of(
                instruction("P1", ICBC, CCB, "30.00"),
                instruction("P2", ICBC, BOC, "20.00"),
                instruction("P3", ICBC, CCB, "25.00"),
                instruction("P4", CCB, BOC, "10.00"),
                instruction("P5", BOC, ICBC, "5.00"),
                instruction("P6", ICBC, BOC, "15.00"),
                instruction("P7", CCB, ICBC, "10.00"),
                instruction("P8", BOC, CCB, "20.00"),
                instruction("P9", ICBC, BOC, "5.00"));

        ClearingResult result = context.clearingEngine().clearMultilateral("IT-NET-1", instructions);

        assertEquals(9, result.instructionCount());
        assertEquals(2, result.settlementTransferCount());
        assertEquals(7, result.savedTransfers());
        assertEquals(Money.cny("-80.00"), result.netPositions().get(ICBC));
        assertEquals(Money.cny("55.00"), result.netPositions().get(CCB));
        assertEquals(Money.cny("25.00"), result.netPositions().get(BOC));

        SettlementBatchReceipt settlement = context.settlementEngine().settleDns(result);
        assertEquals(2, settlement.transferCount());
        assertEquals(Money.cny("999920.00"),
                context.settlementAccountBook().balance(ICBC));
        assertEquals(Money.cny("2000055.00"),
                context.settlementAccountBook().balance(CCB));
        assertEquals(Money.cny("2000025.00"),
                context.settlementAccountBook().balance(BOC));

        List<ReconciliationRecord> internal = instructions.stream()
                .map(instruction -> new ReconciliationRecord(instruction.reference(), instruction.amount()))
                .toList();
        List<ReconciliationRecord> external = List.of(
                new ReconciliationRecord("REF-P1", Money.cny("30.00")),
                new ReconciliationRecord("REF-P2", Money.cny("20.00")),
                new ReconciliationRecord("REF-P3", Money.cny("25.00")),
                new ReconciliationRecord("REF-P4", Money.cny("10.00")),
                new ReconciliationRecord("REF-P5", Money.cny("5.00")),
                new ReconciliationRecord("REF-P6", Money.cny("15.00")),
                new ReconciliationRecord("REF-P7", Money.cny("10.00")),
                new ReconciliationRecord("REF-P8", Money.cny("21.00")),
                new ReconciliationRecord("REF-P9", Money.cny("5.00")),
                new ReconciliationRecord("REF-P10", Money.cny("1.00")));

        ReconciliationReport report = context.reconciliationService()
                .reconcile("IT-NET-1", internal, external);

        assertFalse(report.balanced());
        assertEquals(8, report.matchedCount());
        assertEquals(1, report.byStatus(MatchStatus.AMOUNT_MISMATCH).size());
        assertEquals(1, report.byStatus(MatchStatus.MISSING_INTERNAL).size());
    }

    private ClearingInstruction instruction(String id, BankId debtor, BankId creditor, String amount) {
        return new ClearingInstruction(id, debtor, creditor, Money.cny(amount),
                "REF-" + id, VALUE_DATE);
    }
}
