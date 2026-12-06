package com.banking.clearing.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryLedgerTest {

    private Ledger ledger;
    private AccountId alice;
    private AccountId bob;
    private AccountId equity;

    @BeforeEach
    void setUp() {
        ledger = new InMemoryLedger();
        alice = AccountId.of("CUST-ALICE");
        bob = AccountId.of("CUST-BOB");
        equity = AccountId.of("OPENING-EQUITY");
        ledger.openAccount(alice, "Alice", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("ICBC"), BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(bob, "Bob", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("ICBC"), BranchId.of("ICBC-SH-001"), "CNY");
        ledger.openAccount(equity, "Opening equity", AccountType.OPENING_EQUITY,
                BankId.of("ICBC"), BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-1"), "opening balances", List.of(
                LedgerPosting.credit(alice, Money.cny("1000.00")),
                LedgerPosting.credit(bob, Money.cny("500.00")),
                LedgerPosting.debit(equity, Money.cny("1500.00")))));
    }

    @Test
    void postsBalancedTransferAndComputesNormalBalances() {
        ledger.post(JournalEntry.of(TransactionId.of("TX-1"), "alice to bob", List.of(
                LedgerPosting.debit(alice, Money.cny("300.00")),
                LedgerPosting.credit(bob, Money.cny("300.00")))));

        assertEquals(Money.cny("700.00"), ledger.balance(alice));
        assertEquals(Money.cny("800.00"), ledger.balance(bob));
        assertEquals(2, ledger.journalCount());
        assertEquals(5, ledger.entries().size());
        assertEquals(Money.cny("1500.00"), ledger.balance(equity).negate());
    }

    @Test
    void rejectsDuplicateTransaction() {
        JournalEntry entry = JournalEntry.of(TransactionId.of("TX-1"), "duplicate", List.of(
                LedgerPosting.debit(alice, Money.cny("1.00")),
                LedgerPosting.credit(bob, Money.cny("1.00"))));
        ledger.post(entry);

        assertThrows(DuplicateTransactionException.class, () -> ledger.post(entry));
        assertEquals(2, ledger.journalCount());
    }

    @Test
    void rejectsInsufficientFundsWithoutPartialPosting() {
        assertThrows(InsufficientFundsException.class, () -> ledger.post(
                JournalEntry.of(TransactionId.of("TX-2"), "overdraft", List.of(
                        LedgerPosting.debit(alice, Money.cny("1001.00")),
                        LedgerPosting.credit(bob, Money.cny("1001.00"))))));

        assertEquals(Money.cny("1000.00"), ledger.balance(alice));
        assertEquals(Money.cny("500.00"), ledger.balance(bob));
        assertEquals(1, ledger.journalCount());
    }

    @Test
    void rejectsUnbalancedJournal() {
        assertThrows(IllegalArgumentException.class, () -> JournalEntry.of(
                TransactionId.of("TX-3"), "unbalanced", List.of(
                        LedgerPosting.debit(alice, Money.cny("10.00")),
                        LedgerPosting.credit(bob, Money.cny("9.00")))));
    }
}
