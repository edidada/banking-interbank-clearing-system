package com.banking.clearing.persistence;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.settlement.account.SettlementAccount;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import java.math.BigDecimal;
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
 * SQLite 清算账户账簿：余额、冻结准备金与每次划拨流水全部落库。
 *
 * <p>RTGS 逐笔划拨写 {@code settlement_transfer}；DNS 净额结算按行写
 * {@code settlement_position}，两者都保留历史，便于事后核对。</p>
 */
public final class SqliteSettlementAccountBook implements SettlementAccountBook {

    private static final String COLUMNS = "bank_id, currency, balance, reserved, opened_at";

    private final SqliteDatabase database;
    private final String currency;

    public SqliteSettlementAccountBook(SqliteDatabase database) {
        this(database, Money.CNY);
    }

    public SqliteSettlementAccountBook(SqliteDatabase database, String currency) {
        this.database = database;
        this.currency = currency;
    }

    @Override
    public SettlementAccount open(BankId bank, Money openingBalance) {
        if (!currency.equals(openingBalance.currency())) {
            throw new ValidationException("opening balance currency mismatch");
        }
        return database.transaction(connection -> {
            Instant openedAt = Instant.now();
            String sql = "INSERT INTO settlement_account (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, bank.value());
                statement.setString(2, currency);
                statement.setString(3, SqliteCodec.amount(openingBalance));
                statement.setString(4, "0.00");
                statement.setString(5, SqliteCodec.instant(openedAt));
                statement.executeUpdate();
            } catch (SQLException exception) {
                if (SqliteDatabase.isConstraintViolation(exception)) {
                    throw new DuplicateTransactionException(
                            "settlement account already exists: " + bank);
                }
                throw exception;
            }
            return SettlementAccount.restore(bank, currency, openingBalance,
                    Money.zero(currency));
        });
    }

    @Override
    public SettlementAccount open(BankId bank) {
        return open(bank, Money.zero(currency));
    }

    @Override
    public Optional<SettlementAccount> find(BankId bank) {
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM settlement_account WHERE bank_id = ?")) {
                statement.setString(1, bank.value());
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(mapAccount(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public SettlementAccount require(BankId bank) {
        return find(bank).orElseThrow(() ->
                new NotFoundException("settlement account not found: " + bank));
    }

    @Override
    public Money available(BankId bank) {
        return require(bank).available();
    }

    @Override
    public Money balance(BankId bank) {
        return require(bank).balance();
    }

    @Override
    public List<SettlementAccount> accounts() {
        return database.read(connection -> {
            List<SettlementAccount> accounts = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM settlement_account ORDER BY bank_id");
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    accounts.add(mapAccount(resultSet));
                }
            }
            return List.copyOf(accounts);
        });
    }

    @Override
    public void transfer(BankId from, BankId to, Money amount) {
        if (from.equals(to)) {
            throw new ValidationException("settlement transfer requires different banks");
        }
        database.transaction(connection -> {
            SettlementAccount payer = loadAccount(connection, from);
            SettlementAccount payee = loadAccount(connection, to);
            if (!payer.currency().equals(amount.currency())
                    || !payee.currency().equals(amount.currency())) {
                throw new ValidationException("settlement currency mismatch");
            }
            payer.debit(amount);
            payee.credit(amount);
            persist(connection, payer);
            persist(connection, payee);
            insertTransfer(connection, "RTGS", from, to, amount, null);
            return null;
        });
    }

    @Override
    public void settleNetPositions(Map<BankId, Money> netPositions) {
        if (netPositions == null || netPositions.isEmpty()) {
            return;
        }
        BigDecimal total = netPositions.values().stream()
                .map(Money::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() != 0) {
            throw new ValidationException("net positions must sum to zero");
        }
        database.transaction(connection -> {
            Map<BankId, SettlementAccount> accounts = new LinkedHashMap<>();
            for (Map.Entry<BankId, Money> entry : netPositions.entrySet()) {
                Money amount = entry.getValue();
                if (!currency.equals(amount.currency())) {
                    throw new ValidationException("settlement currency mismatch");
                }
                accounts.put(entry.getKey(), loadAccount(connection, entry.getKey()));
            }
            for (Map.Entry<BankId, Money> entry : netPositions.entrySet()) {
                Money amount = entry.getValue();
                SettlementAccount account = accounts.get(entry.getKey());
                if (amount.isNegative()) {
                    account.debit(amount.abs());
                } else if (amount.isPositive()) {
                    account.credit(amount);
                }
                persist(connection, account);
                if (!amount.isZero()) {
                    insertPosition(connection, entry.getKey(), amount);
                }
            }
            return null;
        });
    }

    private void persist(Connection connection, SettlementAccount account) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE settlement_account SET balance = ?, reserved = ? WHERE bank_id = ?")) {
            statement.setString(1, SqliteCodec.amount(account.balance()));
            statement.setString(2, SqliteCodec.amount(account.reserved()));
            statement.setString(3, account.bank().value());
            statement.executeUpdate();
        }
    }

    private static void insertTransfer(Connection connection, String kind, BankId from, BankId to,
                                       Money amount, String batchId) throws SQLException {
        String sql = "INSERT INTO settlement_transfer (kind, from_bank, to_bank, amount, currency,"
                + " batch_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, kind);
            statement.setString(2, from.value());
            statement.setString(3, to.value());
            statement.setString(4, SqliteCodec.amount(amount));
            statement.setString(5, amount.currency());
            statement.setString(6, batchId);
            statement.setString(7, SqliteCodec.instant(Instant.now()));
            statement.executeUpdate();
        }
    }

    private static void insertPosition(Connection connection, BankId bank, Money amount)
            throws SQLException {
        String sql = "INSERT INTO settlement_position (kind, batch_id, bank_id, amount, currency,"
                + " occurred_at) VALUES ('DNS', ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, null);
            statement.setString(2, bank.value());
            statement.setString(3, SqliteCodec.amount(amount));
            statement.setString(4, amount.currency());
            statement.setString(5, SqliteCodec.instant(Instant.now()));
            statement.executeUpdate();
        }
    }

    private SettlementAccount loadAccount(Connection connection, BankId bank) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT " + COLUMNS + " FROM settlement_account WHERE bank_id = ?")) {
            statement.setString(1, bank.value());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new NotFoundException("settlement account not found: " + bank);
                }
                return mapAccount(resultSet);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to load settlement account: " + bank, exception);
        }
    }

    private static SettlementAccount mapAccount(ResultSet resultSet) throws SQLException {
        String rowCurrency = resultSet.getString("currency");
        return SettlementAccount.restore(
                BankId.of(resultSet.getString("bank_id")),
                rowCurrency,
                SqliteCodec.money(resultSet.getString("balance"), rowCurrency),
                SqliteCodec.money(resultSet.getString("reserved"), rowCurrency));
    }

    @Override
    public String currency() {
        return currency;
    }
}