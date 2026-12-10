package com.banking.clearing.interbank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.directory.BankDirectory;
import com.banking.clearing.directory.BinRegistry;
import com.banking.clearing.directory.SwiftBicDirectory;
import com.banking.clearing.engine.ClearingEngine;
import com.banking.clearing.ledger.InMemoryLedger;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerPosting;
import com.banking.clearing.routing.PaymentRoutingEngine;
import com.banking.clearing.settlement.SettlementEngine;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import com.banking.clearing.settlement.account.InMemorySettlementAccountBook;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InterbankTransferServiceTest {

    private static final BankId ICBC = BankId.of("ICBC");
    private static final BankId CCB = BankId.of("CCB");
    private static final AccountId ICBC_CUSTOMER = AccountId.of("ICBC-CUST");
    private static final AccountId ICBC_CUSTOMER_2 = AccountId.of("ICBC-CUST-2");
    private static final AccountId CCB_CUSTOMER = AccountId.of("CCB-CUST");

    private Ledger ledger;
    private SettlementAccountBook settlementAccounts;
    private InterbankTransferService service;

    @BeforeEach
    void setUp() {
        ledger = new InMemoryLedger();
        AccountId icbcEquity = AccountId.of("ICBC-EQUITY");
        AccountId ccbEquity = AccountId.of("CCB-EQUITY");
        AccountId icbcDueFrom = AccountId.of("CB-DUE-FROM:ICBC");
        AccountId ccbDueFrom = AccountId.of("CB-DUE-FROM:CCB");

        ledger.openAccount(ICBC_CUSTOMER, "ICBC customer", AccountType.CUSTOMER_DEPOSIT,
                ICBC, BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(ICBC_CUSTOMER_2, "ICBC customer 2", AccountType.CUSTOMER_DEPOSIT,
                ICBC, BranchId.of("ICBC-SH-001"), "CNY");
        ledger.openAccount(CCB_CUSTOMER, "CCB customer", AccountType.CUSTOMER_DEPOSIT,
                CCB, BranchId.of("CCB-BJ-001"), "CNY");
        ledger.openAccount(icbcEquity, "ICBC opening", AccountType.OPENING_EQUITY,
                ICBC, BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(ccbEquity, "CCB opening", AccountType.OPENING_EQUITY,
                CCB, BranchId.of("CCB-BJ-001"), "CNY");
        ledger.openAccount(icbcDueFrom, "ICBC due from PBOC", AccountType.CENTRAL_BANK_DUE_FROM,
                ICBC, BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(ccbDueFrom, "CCB due from PBOC", AccountType.CENTRAL_BANK_DUE_FROM,
                CCB, BranchId.of("CCB-BJ-001"), "CNY");

        ledger.post(JournalEntry.of(TransactionId.of("OPEN-ICBC"), "opening ICBC", List.of(
                LedgerPosting.credit(ICBC_CUSTOMER, Money.cny("10000.00")),
                LedgerPosting.debit(icbcDueFrom, Money.cny("1000000.00")),
                LedgerPosting.credit(icbcEquity, Money.cny("990000.00")))));
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-ICBC-2"), "opening ICBC 2", List.of(
                LedgerPosting.credit(ICBC_CUSTOMER_2, Money.cny("100.00")),
                LedgerPosting.debit(icbcEquity, Money.cny("100.00")))));
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-CCB"), "opening CCB", List.of(
                LedgerPosting.credit(CCB_CUSTOMER, Money.cny("5000.00")),
                LedgerPosting.debit(ccbDueFrom, Money.cny("2000000.00")),
                LedgerPosting.credit(ccbEquity, Money.cny("1995000.00")))));

        settlementAccounts = new InMemorySettlementAccountBook();
        settlementAccounts.open(ICBC, Money.cny("1000000.00"));
        settlementAccounts.open(CCB, Money.cny("2000000.00"));

        PaymentRoutingEngine routing = new PaymentRoutingEngine(
                BankDirectory.withDefaultBanks(),
                BinRegistry.withDefaultBins(),
                SwiftBicDirectory.withDefaultBics(),
                Money.cny("500.00"));
        service = new InterbankTransferService(ledger, routing, new ClearingEngine(),
                new SettlementEngine(settlementAccounts), settlementAccounts);
    }

    @Test
    void settlesRtgsAndUpdatesBothBankBooksAndCentralBankAccounts() {
        InterbankPaymentReceipt receipt = service.pay(InterbankPaymentCommand.of(
                TransactionId.of("PAY-1"), ICBC_CUSTOMER, CCB_CUSTOMER, Money.cny("1000.00")));

        assertEquals(PaymentStatus.SETTLED, receipt.status());
        assertEquals(Money.cny("9000.00"), ledger.balance(ICBC_CUSTOMER));
        assertEquals(Money.cny("6000.00"), ledger.balance(CCB_CUSTOMER));
        assertEquals(Money.cny("999000.00"), ledger.balance(AccountId.of("CB-DUE-FROM:ICBC")));
        assertEquals(Money.cny("2001000.00"), ledger.balance(AccountId.of("CB-DUE-FROM:CCB")));
        assertEquals(Money.cny("999000.00"), settlementAccounts.balance(ICBC));
        assertEquals(Money.cny("2001000.00"), settlementAccounts.balance(CCB));
    }

    @Test
    void queuesDnsThenSettlesAtEndOfDay() {
        InterbankPaymentReceipt pending = service.pay(new InterbankPaymentCommand(
                TransactionId.of("PAY-2"), ICBC_CUSTOMER, CCB_CUSTOMER, Money.cny("100.00"),
                "REF-2", java.time.LocalDate.of(2026, 12, 6), "DNS-1"));

        assertEquals(PaymentStatus.PENDING, pending.status());
        assertEquals(Money.cny("100.00"), service.reservedDebit(ICBC_CUSTOMER));
        assertEquals(1, service.pendingPaymentCount("DNS-1"));

        DnsBatchResult result = service.flushDns("DNS-1");

        assertEquals(1, result.paymentReceipts().size());
        assertEquals(PaymentStatus.SETTLED, result.paymentReceipts().get(0).status());
        assertEquals(Money.cny("9900.00"), ledger.balance(ICBC_CUSTOMER));
        assertEquals(Money.cny("5100.00"), ledger.balance(CCB_CUSTOMER));
        assertEquals(Money.cny("999900.00"), settlementAccounts.balance(ICBC));
        assertEquals(0, service.pendingPaymentCount("DNS-1"));
    }

    @Test
    void rejectsSameBankPayment() {
        assertThrows(ValidationException.class, () -> service.pay(InterbankPaymentCommand.of(
                TransactionId.of("PAY-3"), ICBC_CUSTOMER, ICBC_CUSTOMER_2, Money.cny("1.00"))));
    }
}


