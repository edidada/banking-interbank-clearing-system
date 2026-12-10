package com.banking.clearing.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.LedgerPosting;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteLedgerTest {

    private static final AccountId DUE_FROM = AccountId.of("CB-DUE-FROM:ICBC");
    private static final AccountId CUSTOMER = AccountId.of("ICBC-BJ-ALICE");
    private static final TransactionId OPENING = TransactionId.of("OPEN-1");

    @Test
    void persistsAccountsAndJournalsAcrossReopen(@TempDir Path tempDir) {
        Path databaseFile = tempDir.resolve("ledger.db");

        try (SqliteDatabase database = SqliteDatabase.open(databaseFile, true)) {
            SqliteLedger ledger = new SqliteLedger(database);
            openAccounts(ledger);
            ledger.post(openingEntry());

            assertEquals(Money.cny("100.00"), ledger.balance(DUE_FROM));
            assertEquals(Money.cny("100.00"), ledger.balance(CUSTOMER));
            assertThrows(DuplicateTransactionException.class, () -> ledger.post(openingEntry()));
        }

        try (SqliteDatabase database = SqliteDatabase.open(databaseFile, false)) {
            SqliteLedger ledger = new SqliteLedger(database);

            assertEquals(2, ledger.accounts().size());
            assertEquals(1, ledger.journalCount());
            assertEquals(2, ledger.entries().size());
            assertEquals(Money.cny("100.00"), ledger.balance(CUSTOMER));
            assertEquals(openingEntry().postings(),
                    ledger.findJournal(OPENING).orElseThrow().postings());
        }
    }

    @Test
    void rejectsOverdraftWithoutPersistingJournal(@TempDir Path tempDir) {
        try (SqliteDatabase database = SqliteDatabase.open(tempDir.resolve("overdraft.db"), true)) {
            SqliteLedger ledger = new SqliteLedger(database);
            openAccounts(ledger);

            JournalEntry overdraft = JournalEntry.of(TransactionId.of("BAD-1"), "overdraft", List.of(
                    LedgerPosting.debit(CUSTOMER, Money.cny("10.00")),
                    LedgerPosting.credit(DUE_FROM, Money.cny("10.00"))));

            assertThrows(RuntimeException.class, () -> ledger.post(overdraft));
            assertEquals(0, ledger.journalCount());
            assertTrue(ledger.findJournal(TransactionId.of("BAD-1")).isEmpty());
        }
    }

    private static void openAccounts(SqliteLedger ledger) {
        ledger.openAccount(DUE_FROM, "存放央行款项 ICBC",
                AccountType.CENTRAL_BANK_DUE_FROM, BankId.of("ICBC"),
                BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(CUSTOMER, "客户 ICBC-BJ-ALICE",
                AccountType.CUSTOMER_DEPOSIT, BankId.of("ICBC"),
                BranchId.of("ICBC-BJ-001"), "CNY");
    }

    private static JournalEntry openingEntry() {
        return JournalEntry.of(OPENING, "opening balance", List.of(
                LedgerPosting.debit(DUE_FROM, Money.cny("100.00")),
                LedgerPosting.credit(CUSTOMER, Money.cny("100.00"))));
    }
}