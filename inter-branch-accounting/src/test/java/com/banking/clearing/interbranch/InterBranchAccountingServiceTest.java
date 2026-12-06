package com.banking.clearing.interbranch;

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

class InterBranchAccountingServiceTest {

    private Ledger ledger;
    private InterBranchAccountingService service;
    private AccountId beijingCustomer;
    private AccountId shanghaiCustomer;

    @BeforeEach
    void setUp() {
        ledger = new InMemoryLedger();
        service = new InterBranchAccountingService(ledger);
        beijingCustomer = AccountId.of("ICBC-BJ-CUST");
        shanghaiCustomer = AccountId.of("ICBC-SH-CUST");
        AccountId equity = AccountId.of("ICBC-OPENING");
        BankId icbc = BankId.of("ICBC");
        ledger.openAccount(beijingCustomer, "Beijing customer", AccountType.CUSTOMER_DEPOSIT,
                icbc, BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.openAccount(shanghaiCustomer, "Shanghai customer", AccountType.CUSTOMER_DEPOSIT,
                icbc, BranchId.of("ICBC-SH-001"), "CNY");
        ledger.openAccount(equity, "Opening", AccountType.OPENING_EQUITY,
                icbc, BranchId.of("ICBC-BJ-001"), "CNY");
        ledger.post(JournalEntry.of(TransactionId.of("OPEN"), "opening", List.of(
                LedgerPosting.credit(beijingCustomer, Money.cny("10000.00")),
                LedgerPosting.credit(shanghaiCustomer, Money.cny("5000.00")),
                LedgerPosting.debit(equity, Money.cny("15000.00")))));
    }

    @Test
    void recordsDueToAndDueFromAndKeepsDepositTotalStable() {
        InterBranchTransferReceipt receipt = service.transfer(new InterBranchTransferCommand(
                TransactionId.of("IB-1"), beijingCustomer, shanghaiCustomer,
                Money.cny("1000.00"), "inter-branch transfer"));

        assertEquals(Money.cny("9000.00"), ledger.balance(beijingCustomer));
        assertEquals(Money.cny("6000.00"), ledger.balance(shanghaiCustomer));
        assertEquals(Money.cny("15000.00"),
                ledger.balance(beijingCustomer).add(ledger.balance(shanghaiCustomer)));

        BranchPosition beijing = service.position(BranchId.of("ICBC-BJ-001"));
        BranchPosition shanghai = service.position(BranchId.of("ICBC-SH-001"));
        assertEquals(Money.cny("1000.00"), beijing.dueTo());
        assertEquals(Money.cny("-1000.00"), beijing.netPosition());
        assertEquals(Money.cny("1000.00"), shanghai.dueFrom());
        assertEquals(Money.cny("1000.00"), shanghai.netPosition());
        assertEquals(receipt.sourceDueToAccount(),
                AccountId.of("IB-DUE-TO:ICBC:ICBC-BJ-001"));
    }

    @Test
    void rejectsAccountsFromDifferentBanks() {
        AccountId ccbCustomer = AccountId.of("CCB-CUST");
        ledger.openAccount(ccbCustomer, "CCB customer", AccountType.CUSTOMER_DEPOSIT,
                BankId.of("CCB"), BranchId.of("CCB-BJ-001"), "CNY");

        assertThrows(ValidationException.class, () -> service.transfer(new InterBranchTransferCommand(
                TransactionId.of("IB-2"), beijingCustomer, ccbCustomer,
                Money.cny("1.00"), "invalid")));
    }
}
