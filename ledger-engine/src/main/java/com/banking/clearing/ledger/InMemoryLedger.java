package com.banking.clearing.ledger;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 内存账务引擎。
 *
 * <p>写入使用单一锁保证凭证原子性；事务号唯一，重复提交直接拒绝，防止重复记账。</p>
 */
public final class InMemoryLedger implements Ledger {

    private final Map<AccountId, LedgerAccount> accounts = new ConcurrentHashMap<>();
    private final Map<TransactionId, JournalEntry> journals = new ConcurrentHashMap<>();
    private final List<PostedEntry> entries = new CopyOnWriteArrayList<>();
    private final Object writeLock = new Object();

    @Override
    public synchronized LedgerAccount openAccount(AccountId id, String name, AccountType type,
                                                  BankId bank, BranchId branch, String currency) {
        if (accounts.containsKey(id)) {
            throw new DuplicateTransactionException("account already exists: " + id);
        }
        LedgerAccount account = new LedgerAccount(id, name, type, bank, branch, currency, Instant.now());
        accounts.put(id, account);
        return account;
    }

    @Override
    public Optional<LedgerAccount> findAccount(AccountId id) {
        return Optional.ofNullable(accounts.get(id));
    }

    @Override
    public LedgerAccount requireAccount(AccountId id) {
        return findAccount(id).orElseThrow(() -> new NotFoundException("account not found: " + id));
    }

    @Override
    public Money balance(AccountId id) {
        return requireAccount(id).balance();
    }

    @Override
    public List<LedgerAccount> accounts() {
        return List.copyOf(accounts.values());
    }

    @Override
    public void post(JournalEntry entry) {
        synchronized (writeLock) {
            if (journals.containsKey(entry.transactionId())) {
                throw new DuplicateTransactionException(
                        "transaction already posted: " + entry.transactionId());
            }

            Map<AccountId, Money> projected = new HashMap<>();
            for (LedgerPosting posting : entry.postings()) {
                LedgerAccount account = requireAccount(posting.accountId());
                Money delta = account.signedDelta(posting.direction(), posting.amount());
                projected.merge(posting.accountId(), delta, Money::add);
            }

            projected.forEach((accountId, delta) -> {
                LedgerAccount account = requireAccount(accountId);
                account.validateBalance(account.balance().add(delta));
            });

            List<PostedEntry> newEntries = new ArrayList<>(entry.postings().size());
            for (LedgerPosting posting : entry.postings()) {
                LedgerAccount account = requireAccount(posting.accountId());
                account.apply(posting.direction(), posting.amount());
                newEntries.add(new PostedEntry(
                        entry.transactionId(),
                        posting.accountId(),
                        posting.direction(),
                        posting.amount(),
                        entry.description(),
                        entry.postedAt()));
            }
            entries.addAll(newEntries);
            journals.put(entry.transactionId(), entry);
        }
    }

    @Override
    public List<PostedEntry> entries() {
        return List.copyOf(entries);
    }

    @Override
    public Optional<JournalEntry> findJournal(TransactionId transactionId) {
        return Optional.ofNullable(journals.get(transactionId));
    }

    @Override
    public int journalCount() {
        return journals.size();
    }
}
