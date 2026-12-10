package com.banking.clearing.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteSettlementAccountBookTest {

    private static final BankId ICBC = BankId.of("ICBC");
    private static final BankId CCB = BankId.of("CCB");

    @Test
    void persistsBalancesAndWritesTransferHistory(@TempDir Path tempDir) {
        Path databaseFile = tempDir.resolve("settlement.db");

        try (SqliteDatabase database = SqliteDatabase.open(databaseFile, true)) {
            SqliteSettlementAccountBook book = new SqliteSettlementAccountBook(database);
            book.open(ICBC, Money.cny("1000.00"));
            book.open(CCB, Money.cny("500.00"));

            book.transfer(ICBC, CCB, Money.cny("200.00"));

            assertEquals(Money.cny("800.00"), book.balance(ICBC));
            assertEquals(Money.cny("700.00"), book.balance(CCB));
            assertEquals(1, count(database, "settlement_transfer"));
            assertThrows(InsufficientFundsException.class,
                    () -> book.transfer(CCB, ICBC, Money.cny("100000.00")));
            assertEquals(1, count(database, "settlement_transfer"));
        }

        try (SqliteDatabase database = SqliteDatabase.open(databaseFile, false)) {
            SqliteSettlementAccountBook book = new SqliteSettlementAccountBook(database);
            assertEquals(Money.cny("800.00"), book.balance(ICBC));
            assertEquals(Money.cny("700.00"), book.balance(CCB));
            assertEquals(2, book.accounts().size());
        }
    }

    @Test
    void appliesNetPositionsAndKeepsHistory(@TempDir Path tempDir) {
        try (SqliteDatabase database = SqliteDatabase.open(tempDir.resolve("netting.db"), true)) {
            SqliteSettlementAccountBook book = new SqliteSettlementAccountBook(database);
            book.open(ICBC, Money.cny("1000.00"));
            book.open(CCB, Money.cny("1000.00"));

            Map<BankId, Money> netPositions = new LinkedHashMap<>();
            netPositions.put(ICBC, Money.cny("-80.00"));
            netPositions.put(CCB, Money.cny("80.00"));
            book.settleNetPositions(netPositions);

            assertEquals(Money.cny("920.00"), book.balance(ICBC));
            assertEquals(Money.cny("1080.00"), book.balance(CCB));
            assertEquals(2, count(database, "settlement_position"));
        }
    }

    private static int count(SqliteDatabase database, String table) {
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM " + table);
                 ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        });
    }
}