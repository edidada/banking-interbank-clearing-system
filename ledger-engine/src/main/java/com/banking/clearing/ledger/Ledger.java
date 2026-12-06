package com.banking.clearing.ledger;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.List;
import java.util.Optional;

/** 账务引擎抽象。 */
public interface Ledger {

    LedgerAccount openAccount(AccountId id, String name, AccountType type,
                              BankId bank, BranchId branch, String currency);

    default LedgerAccount ensureAccount(AccountId id, String name, AccountType type,
                                        BankId bank, BranchId branch, String currency) {
        return findAccount(id).orElseGet(() -> openAccount(id, name, type, bank, branch, currency));
    }

    Optional<LedgerAccount> findAccount(AccountId id);

    LedgerAccount requireAccount(AccountId id);

    Money balance(AccountId id);

    List<LedgerAccount> accounts();

    void post(JournalEntry entry);

    List<PostedEntry> entries();

    Optional<JournalEntry> findJournal(TransactionId transactionId);

    int journalCount();
}
