package com.banking.clearing.common.money;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void addsAndSubtractsWithExactDecimalArithmetic() {
        Money ten = Money.cny("10.10");
        Money five = Money.cny("5.05");

        assertEquals(Money.cny("15.15"), ten.add(five));
        assertEquals(Money.cny("5.05"), ten.subtract(five));
        assertEquals(new BigDecimal("15.15"), ten.add(five).amount());
    }

    @Test
    void rejectsMoreThanTwoDecimalPlaces() {
        assertThrows(ArithmeticException.class, () -> Money.cny("1.005"));
    }

    @Test
    void rejectsCurrencyMismatch() {
        Money cny = Money.cny("1.00");
        Money usd = Money.of("1.00", "USD");

        assertThrows(IllegalArgumentException.class, () -> cny.add(usd));
    }

    @Test
    void supportsNegativeNetPositions() {
        Money net = Money.cny("-125.50");

        assertEquals(Money.cny("-125.50"), net);
        assertEquals(Money.cny("125.50"), net.abs());
        assertEquals(Money.cny("125.50"), net.negate());
    }
}
