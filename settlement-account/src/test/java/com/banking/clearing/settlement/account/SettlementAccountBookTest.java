package com.banking.clearing.settlement.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettlementAccountBookTest {

    private final BankId icbc = BankId.of("ICBC");
    private final BankId ccb = BankId.of("CCB");
    private SettlementAccountBook book;

    @BeforeEach
    void setUp() {
        book = new InMemorySettlementAccountBook();
        book.open(icbc, Money.cny("1000000.00"));
        book.open(ccb, Money.cny("2000000.00"));
    }

    @Test
    void transfersBetweenSettlementAccounts() {
        book.transfer(icbc, ccb, Money.cny("1000.00"));

        assertEquals(Money.cny("999000.00"), book.balance(icbc));
        assertEquals(Money.cny("2001000.00"), book.balance(ccb));
    }

    @Test
    void rejectsInsufficientLiquidityAndKeepsBalances() {
        assertThrows(InsufficientFundsException.class,
                () -> book.transfer(icbc, ccb, Money.cny("1000001.00")));
        assertEquals(Money.cny("1000000.00"), book.balance(icbc));
        assertEquals(Money.cny("2000000.00"), book.balance(ccb));
    }

    @Test
    void settlesNetPositionsAtomically() {
        Map<BankId, Money> net = new LinkedHashMap<>();
        net.put(icbc, Money.cny("-500.00"));
        net.put(ccb, Money.cny("500.00"));

        book.settleNetPositions(net);

        assertEquals(Money.cny("999500.00"), book.balance(icbc));
        assertEquals(Money.cny("2000500.00"), book.balance(ccb));
    }

    @Test
    void reserveReducesAvailableButNotBalance() {
        SettlementAccount account = book.require(icbc);
        account.reserve(Money.cny("100000.00"));

        assertEquals(Money.cny("1000000.00"), account.balance());
        assertEquals(Money.cny("900000.00"), account.available());
        assertThrows(InsufficientFundsException.class,
                () -> book.transfer(icbc, ccb, Money.cny("900001.00")));
    }
}

