package com.banking.clearing.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClearingEngineTest {

    private static final LocalDate VALUE_DATE = LocalDate.of(2026, 12, 6);
    private static final BankId A = BankId.of("BANK-A");
    private static final BankId B = BankId.of("BANK-B");
    private static final BankId C = BankId.of("BANK-C");

    private final ClearingEngine engine = new ClearingEngine();

    @Test
    void reducesNineInstructionsToTwoSettlementTransfers() {
        List<ClearingInstruction> instructions = List.of(
                instruction("P1", A, B, "30.00"),
                instruction("P2", A, C, "20.00"),
                instruction("P3", A, B, "25.00"),
                instruction("P4", B, C, "10.00"),
                instruction("P5", C, A, "5.00"),
                instruction("P6", A, C, "15.00"),
                instruction("P7", B, A, "10.00"),
                instruction("P8", C, B, "20.00"),
                instruction("P9", A, C, "5.00"));

        ClearingResult result = engine.clearMultilateral("BATCH-1", instructions);

        assertEquals(9, result.instructionCount());
        assertEquals(Money.cny("140.00"), result.grossAmount());
        assertEquals(Money.cny("-80.00"), result.netPositions().get(A));
        assertEquals(Money.cny("55.00"), result.netPositions().get(B));
        assertEquals(Money.cny("25.00"), result.netPositions().get(C));
        assertEquals(2, result.settlementTransferCount());
        assertEquals(Money.cny("80.00"), result.totalSettlementAmount());
        assertEquals(7, result.savedTransfers());
        assertEquals(A, result.settlementInstructions().get(0).debtorBank());
        assertEquals(B, result.settlementInstructions().get(0).creditorBank());
        assertEquals(Money.cny("55.00"), result.settlementInstructions().get(0).amount());
    }

    @Test
    void bilateralNettingUsesCanonicalBankPairOrder() {
        List<ClearingInstruction> instructions = List.of(
                instruction("P1", A, B, "100.00"),
                instruction("P2", C, A, "60.00"),
                instruction("P3", B, C, "40.00"));

        Map<BankPair, Money> result = engine.calculateBilateral(instructions);

        assertEquals(Money.cny("-100.00"), result.get(BankPair.of(A, B)));
        assertEquals(Money.cny("60.00"), result.get(BankPair.of(A, C)));
        assertEquals(Money.cny("-40.00"), result.get(BankPair.of(B, C)));
    }

    @Test
    void circularPaymentsNeedNoSettlementTransfer() {
        List<ClearingInstruction> instructions = List.of(
                instruction("P1", A, B, "10.00"),
                instruction("P2", B, C, "10.00"),
                instruction("P3", C, A, "10.00"));

        ClearingResult result = engine.clearMultilateral("BATCH-2", instructions);

        assertEquals(0, result.settlementTransferCount());
        assertTrue(result.netPositions().values().stream().allMatch(Money::isZero));
    }

    @Test
    void rejectsDuplicateInstructionIdsAndSameBankInstructions() {
        assertThrows(IllegalArgumentException.class, () -> engine.clearMultilateral("BATCH-3", List.of(
                instruction("DUP", A, B, "1.00"),
                instruction("DUP", B, C, "1.00"))));

        assertThrows(IllegalArgumentException.class,
                () -> instruction("SAME", A, A, "1.00"));
    }

    private ClearingInstruction instruction(String id, BankId debtor, BankId creditor, String amount) {
        return new ClearingInstruction(id, debtor, creditor, Money.cny(amount),
                "REF-" + id, VALUE_DATE);
    }
}
