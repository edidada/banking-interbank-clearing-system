package com.banking.clearing.persistence;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.Direction;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import com.banking.clearing.ledger.PostedEntry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * SQLite 账务引擎：账户、凭证与分录全部落库，凭证写入在一个事务内完成。
 *
 * <p>余额由借贷累计重算，不单独存冗余余额；交易号主键保证幂等。</p>
 */
public final class SqliteLedger implements Ledger {

    private static final String ACCOUNT_COLUMNS =
            "id, name, account_type, bank_id, branch_id, currency, opened_at, debit_total, credit_total";

    private final SqliteDatabase database;

    public SqliteLedger(SqliteDatabase database) {
        this.database = database;
    }

    @Override
    public LedgerAccount openAccount(AccountId id, String name, AccountType type, BankId bank,
                                     BranchId branch, String currency) {
        return database.transaction(connection -> {
            Instant openedAt = Instant.now();
            String sql = "INSERT INTO ledger_account (" + ACCOUNT_COLUMNS
                    + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, id.value());
                statement.setString(2, name);
                statement.setString(3, type.name());
                statement.setString(4, bank.value());
                statement.setString(5, branch.value());
                statement.setString(6, currency);
                statement.setString(7, SqliteCodec.instant(openedAt));
                statement.setString(8, "0.00");
                statement.setString(9, "0.00");
                statement.executeUpdate();
            } catch (SQLException exception) {
                if (SqliteDatabase.isConstraintViolation(exception)) {
                    throw new DuplicateTransactionException("account already exists: " + id);
                }
                throw exception;
            }
            return new LedgerAccount(id, name, type, bank, branch, currency, openedAt);
        });
    }

    @Override
    public Optional<LedgerAccount> findAccount(AccountId id) {
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + ACCOUNT_COLUMNS + " FROM ledger_account WHERE id = ?")) {
                statement.setString(1, id.value());
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(mapAccount(resultSet)) : Optional.empty();
                }
            }
        });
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
        return database.read(connection -> {
            List<LedgerAccount> accounts = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + ACCOUNT_COLUMNS + " FROM ledger_account ORDER BY id");
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    accounts.add(mapAccount(resultSet));
                }
            }
            return List.copyOf(accounts);
        });
    }

    @Override
    public void post(JournalEntry entry) {
        database.transaction(connection -> {
            if (journalExists(connection, entry.transactionId())) {
                throw new DuplicateTransactionException(
                        "transaction already posted: " + entry.transactionId());
            }

            Map<AccountId, LedgerAccount> accounts = new LinkedHashMap<>();
            Map<AccountId, Money> deltas = new LinkedHashMap<>();
            Map<AccountId, Money> debits = new LinkedHashMap<>();
            Map<AccountId, Money> credits = new LinkedHashMap<>();

            for (LedgerPosting posting : entry.postings()) {
                LedgerAccount account = accounts.computeIfAbsent(posting.accountId(),
                        accountId -> loadAccount(connection, accountId));
                Money delta = account.signedDelta(posting.direction(), posting.amount());
                deltas.merge(posting.accountId(), delta, Money::add);
                if (posting.direction() == Direction.DEBIT) {
                    debits.merge(posting.accountId(), posting.amount(), Money::add);
                } else {
                    credits.merge(posting.accountId(), posting.amount(), Money::add);
                }
            }

            deltas.forEach((accountId, delta) -> {
                LedgerAccount account = accounts.get(accountId);
                account.validateBalance(account.balance().add(delta));
            });

            insertJournal(connection, entry);
            insertPostings(connection, entry);
            updateTotals(connection, accounts, debits, credits);
            return null;
        });
    }

    @Override
    public List<PostedEntry> entries() {
        return database.read(connection -> {
            List<PostedEntry> entries = new ArrayList<>();
            String sql = "SELECT p.transaction_id, p.account_id, p.direction, p.amount, p.currency,"
                    + " j.description, j.posted_at FROM posting p"
                    + " JOIN journal_entry j ON j.transaction_id = p.transaction_id ORDER BY p.id";
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    entries.add(new PostedEntry(
                            TransactionId.of(resultSet.getString("transaction_id")),
                            AccountId.of(resultSet.getString("account_id")),
                            Direction.valueOf(resultSet.getString("direction")),
                            SqliteCodec.money(resultSet.getString("amount"),
                                    resultSet.getString("currency")),
                            resultSet.getString("description"),
                            SqliteCodec.instant(resultSet.getString("posted_at"))));
                }
            }
            return List.copyOf(entries);
        });
    }

    @Override
    public Optional<JournalEntry> findJournal(TransactionId transactionId) {
        return database.read(connection -> {
            String description;
            Instant postedAt;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT description, posted_at FROM journal_entry WHERE transaction_id = ?")) {
                statement.setString(1, transactionId.value());
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        return Optional.empty();
                    }
                    description = resultSet.getString("description");
                    postedAt = SqliteCodec.instant(resultSet.getString("posted_at"));
                }
            }

            List<LedgerPosting> postings = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT account_id, direction, amount, currency FROM posting"
                            + " WHERE transaction_id = ? ORDER BY sequence")) {
                statement.setString(1, transactionId.value());
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        postings.add(new LedgerPosting(
                                AccountId.of(resultSet.getString("account_id")),
                                Direction.valueOf(resultSet.getString("direction")),
                                SqliteCodec.money(resultSet.getString("amount"),
                                        resultSet.getString("currency"))));
                    }
                }
            }
            return Optional.of(new JournalEntry(transactionId, description, postings, postedAt));
        });
    }

    @Override
    public int journalCount() {
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM journal_entry");
                 ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        });
    }

    private LedgerAccount loadAccount(Connection connection, AccountId id) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT " + ACCOUNT_COLUMNS + " FROM ledger_account WHERE id = ?")) {
            statement.setString(1, id.value());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new NotFoundException("account not found: " + id);
                }
                return mapAccount(resultSet);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to load account: " + id, exception);
        }
    }

    private static boolean journalExists(Connection connection, TransactionId transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM journal_entry WHERE transaction_id = ?")) {
            statement.setString(1, transactionId.value());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private static void insertJournal(Connection connection, JournalEntry entry) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO journal_entry (transaction_id, description, posted_at) VALUES (?, ?, ?)")) {
            statement.setString(1, entry.transactionId().value());
            statement.setString(2, entry.description());
            statement.setString(3, SqliteCodec.instant(entry.postedAt()));
            statement.executeUpdate();
        }
    }

    private static void insertPostings(Connection connection, JournalEntry entry) throws SQLException {
        String sql = "INSERT INTO posting (transaction_id, sequence, account_id, direction, amount, currency)"
                + " VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int sequence = 0;
            for (LedgerPosting posting : entry.postings()) {
                sequence++;
                statement.setString(1, entry.transactionId().value());
                statement.setInt(2, sequence);
                statement.setString(3, posting.accountId().value());
                statement.setString(4, posting.direction().name());
                statement.setString(5, SqliteCodec.amount(posting.amount()));
                statement.setString(6, posting.amount().currency());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void updateTotals(Connection connection, Map<AccountId, LedgerAccount> accounts,
                                     Map<AccountId, Money> debits,
                                     Map<AccountId, Money> credits) throws SQLException {
        String sql = "UPDATE ledger_account SET debit_total = ?, credit_total = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Map.Entry<AccountId, LedgerAccount> entry : accounts.entrySet()) {
                LedgerAccount account = entry.getValue();
                String currency = account.currency();
                Money debitTotal = account.debitTotal().add(
                        debits.getOrDefault(entry.getKey(), Money.zero(currency)));
                Money creditTotal = account.creditTotal().add(
                        credits.getOrDefault(entry.getKey(), Money.zero(currency)));
                statement.setString(1, SqliteCodec.amount(debitTotal));
                statement.setString(2, SqliteCodec.amount(creditTotal));
                statement.setString(3, entry.getKey().value());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static LedgerAccount mapAccount(ResultSet resultSet) throws SQLException {
        String currency = resultSet.getString("currency");
        return LedgerAccount.restore(
                AccountId.of(resultSet.getString("id")),
                resultSet.getString("name"),
                AccountType.valueOf(resultSet.getString("account_type")),
                BankId.of(resultSet.getString("bank_id")),
                BranchId.of(resultSet.getString("branch_id")),
                currency,
                SqliteCodec.instant(resultSet.getString("opened_at")),
                SqliteCodec.money(resultSet.getString("debit_total"), currency),
                SqliteCodec.money(resultSet.getString("credit_total"), currency));
    }
}