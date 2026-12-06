package com.banking.clearing.intrabank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.InMemoryLedger;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerPosting;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IntraBankTransferServiceTest {

    private Ledger ledger;
    private IntraBankTransferService service;
    private AccountId alice;
    private AccountId bob;

    @BeforeEach
    void setUp() {
        ledger = new InMemoryLedger();
        service = new IntraBankTransferService(ledger);
        alice = AccountId.of("CUST-ALICE");
        bob = AccountId.of("CUST-BOB");
        AccountId equity = AccountId.of("OPENING");
        ledger.openAccount(alice, "Alice", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("ICBC"), BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(bob, "Bob", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("ICBC"), BranchId.of("ICBC-SH-001"), "CNY");
        ledger.openAccount(equity, "Opening", AccountType.OPENING_EQUITY,
                BankId.of("ICBC"), BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.post(JournalEntry.of(TransactionId.of("OPEN"), "opening", List.of(
                LedgerPosting.credit(alice, Money.cny("10000.00")),
                LedgerPosting.credit(bob, Money.cny("5000.00")),
                LedgerPosting.debit(equity, Money.cny("15000.00")))));
    }

    @Test
    void transfersBetweenBranchesWithoutChangingTotalDeposits() {
        TransferReceipt receipt = service.transfer(new TransferCommand(
                TransactionId.of("TRX-1"), alice, bob, Money.cny("1000.00"), "rent"));

        assertEquals(Money.cny("9000.00"), receipt.sourceBalance());
        assertEquals(Money.cny("6000.00"), receipt.targetBalance());
        assertEquals(Money.cny("15000.00"),
                ledger.balance(alice).add(ledger.balance(bob)));
    }

    @Test
    void rejectsCrossBankTransfer() {
        AccountId ccbAccount = AccountId.of("CCB-CUSTOMER");
        ledger.openAccount(ccbAccount, "CCB customer", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("CCB"), BranchId.of("CCB-BJ-001"), "CNY");

        assertThrows(ValidationException.class, () -> service.transfer(new TransferCommand(
                TransactionId.of("TRX-2"), alice, ccbAccount, Money.cny("1.00"), "invalid")));
    }
}
