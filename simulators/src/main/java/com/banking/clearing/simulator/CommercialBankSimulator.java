package com.banking.clearing.simulator;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import java.util.List;

/** 商业银行模拟器：客户账户开立与余额查询。 */
public final class CommercialBankSimulator {

    private final BankId bank;
    private final Ledger ledger;
    private final AccountId equityAccount;

    public CommercialBankSimulator(BankId bank, Ledger ledger) {
        this.bank = bank;
        this.ledger = ledger;
        this.equityAccount = AccountId.of("OPENING-EQUITY:" + bank);
    }

    public LedgerAccount openCustomerAccount(AccountId accountId, BranchId branch, Money openingBalance) {
        LedgerAccount account = ledger.openAccount(accountId, "客户 " + accountId,
                AccountType.CUSTOMER_DEPOSIT, bank, branch, openingBalance.currency());
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-CUST-" + accountId),
                "opening customer balance",
                List.of(LedgerPosting.debit(equityAccount, openingBalance),
                        LedgerPosting.credit(accountId, openingBalance))));
        return account;
    }

    public Money balance(AccountId accountId) {
        return ledger.balance(accountId);
    }

    public BankId bank() {
        return bank;
    }
}
