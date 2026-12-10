package com.banking.clearing.liquidity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import com.banking.clearing.settlement.account.InMemorySettlementAccountBook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiquidityManagementServiceTest {

    private final BankId icbc = BankId.of("ICBC");
    private SettlementAccountBook book;
    private LiquidityManagementService service;

    @BeforeEach
    void setUp() {
        book = new InMemorySettlementAccountBook();
        book.open(icbc, Money.cny("1000000.00"));
        service = new LiquidityManagementService(book);
        service.setMinimumRequired(icbc, Money.cny("500000.00"));
    }

    @Test
    void reportsSurplusAndBreach() {
        LiquidityPosition before = service.position(icbc);
        assertEquals(Money.cny("500000.00"), before.surplus());
        assertFalse(before.breached());

        LiquidityPosition projected = service.projectPayment(icbc, Money.cny("600000.00"));
        assertEquals(Money.cny("400000.00"), projected.available());
        assertEquals(Money.cny("-100000.00"), projected.surplus());
        assertTrue(projected.breached());
    }

    @Test
    void reservationReducesAvailableLiquidity() {
        book.require(icbc).reserve(Money.cny("200000.00"));

        LiquidityPosition position = service.position(icbc);

        assertEquals(Money.cny("1000000.00"), position.balance());
        assertEquals(Money.cny("200000.00"), position.reserved());
        assertEquals(Money.cny("800000.00"), position.available());
        assertEquals(Money.cny("300000.00"), position.surplus());
    }
}


