package com.banking.clearing.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingEngine;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClearingRepositoryTest {

    @Test
    void storesBatchInstructionsPositionsAndSettlementInstructions(@TempDir Path tempDir) {
        try (SqliteDatabase database = SqliteDatabase.open(tempDir.resolve("clearing.db"), true)) {
            ClearingRepository repository = new ClearingRepository(database);
            List<ClearingInstruction> instructions = solidBatch();
            ClearingResult result = new ClearingEngine()
                    .clearMultilateral("BATCH-1", instructions);

            repository.saveBatch(result, instructions);

            assertEquals(1, count(database, "clearing_batch"));
            assertEquals(3, count(database, "clearing_instruction"));
            assertEquals(3, count(database, "clearing_net_position"));
            assertEquals(2, count(database, "clearing_settlement_instruction"));
            assertEquals(Money.cny("60.00"), grossAmount(database));
            assertThrows(DuplicateTransactionException.class,
                    () -> repository.saveBatch(result, instructions));
        }
    }

    private static List<ClearingInstruction> solidBatch() {
        return List.of(
                instruction("P1", "ICBC", "CCB", "30.00"),
                instruction("P2", "ICBC", "BOC", "20.00"),
                instruction("P3", "CCB", "BOC", "10.00"));
    }

    private static ClearingInstruction instruction(String id, String debtor, String creditor,
                                                   String amount) {
        return new ClearingInstruction(id, BankId.of(debtor), BankId.of(creditor),
                Money.cny(amount), "REF-" + id, LocalDate.of(2026, 12, 10));
    }

    private static Money grossAmount(SqliteDatabase database) {
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT gross_amount FROM clearing_batch WHERE batch_id = 'BATCH-1'");
                 ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return Money.cny(resultSet.getString(1));
            }
        });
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