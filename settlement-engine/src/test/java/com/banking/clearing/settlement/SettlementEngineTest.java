package com.banking.clearing.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import com.banking.clearing.settlement.account.InMemorySettlementAccountBook;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettlementEngineTest {

    private final BankId icbc = BankId.of("ICBC");
    private final BankId ccb = BankId.of("CCB");
    private SettlementAccountBook book;
    private SettlementEngine engine;

    @BeforeEach
    void setUp() {
        book = new InMemorySettlementAccountBook();
        book.open(icbc, Money.cny("1000000.00"));
        book.open(ccb, Money.cny("2000000.00"));
        engine = new SettlementEngine(book);
    }

    @Test
    void settlesRtgsInstructionImmediately() {
        SettlementReceipt receipt = engine.settleRtgs(new SettlementInstruction(
                "SI-1", icbc, ccb, Money.cny("1000.00"), "B-1", LocalDate.of(2026, 12, 6)));

        assertEquals(SettlementStatus.SETTLED, receipt.status());
        assertEquals(Money.cny("999000.00"), book.balance(icbc));
        assertEquals(Money.cny("2001000.00"), book.balance(ccb));
    }

    @Test
    void settlesDnsBatchFromNetPositions() {
        Map<BankId, Money> net = new LinkedHashMap<>();
        net.put(icbc, Money.cny("-500.00"));
        net.put(ccb, Money.cny("500.00"));
        ClearingResult result = new ClearingResult("B-2", 9, Money.cny("500.00"), net,
                List.of(new SettlementInstruction("SI-2", icbc, ccb, Money.cny("500.00"),
                        "B-2", LocalDate.of(2026, 12, 6))),
                Instant.now());

        SettlementBatchReceipt receipt = engine.settleDns(result);

        assertEquals(1, receipt.transferCount());
        assertEquals(Money.cny("500.00"), receipt.totalSettledAmount());
        assertEquals(Money.cny("999500.00"), book.balance(icbc));
        assertEquals(Money.cny("2000500.00"), book.balance(ccb));
    }

    @Test
    void rejectsRtgsWhenLiquidityIsInsufficient() {
        assertThrows(InsufficientFundsException.class, () -> engine.settleRtgs(new SettlementInstruction(
                "SI-3", icbc, ccb, Money.cny("1000001.00"), "B-3", LocalDate.of(2026, 12, 6))));
        assertEquals(Money.cny("1000000.00"), book.balance(icbc));
        assertTrue(book.balance(ccb).isPositive());
    }
}


