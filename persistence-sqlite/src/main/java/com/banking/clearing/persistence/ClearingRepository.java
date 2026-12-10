package com.banking.clearing.persistence;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 清分结果持久化：批次、原始指令、净头寸与最终划拨指令。
 *
 * <p>一个批次的所有行在同一事务内写入；批次号主键保证重复清分不会重复入库。</p>
 */
public final class ClearingRepository {

    private final SqliteDatabase database;

    public ClearingRepository(SqliteDatabase database) {
        this.database = database;
    }

    public void saveBatch(ClearingResult result, List<ClearingInstruction> instructions) {
        database.transaction(connection -> {
            insertBatch(connection, result);
            insertInstructions(connection, result, instructions);
            insertNetPositions(connection, result);
            insertSettlementInstructions(connection, result);
            return null;
        });
    }

    private static void insertBatch(Connection connection, ClearingResult result) throws SQLException {
        String sql = "INSERT INTO clearing_batch (batch_id, currency, gross_amount, instruction_count,"
                + " settlement_transfer_count, cleared_at) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, result.batchId());
            statement.setString(2, result.grossAmount().currency());
            statement.setString(3, SqliteCodec.amount(result.grossAmount()));
            statement.setInt(4, result.instructionCount());
            statement.setInt(5, result.settlementTransferCount());
            statement.setString(6, SqliteCodec.instant(result.clearedAt()));
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (SqliteDatabase.isConstraintViolation(exception)) {
                throw new DuplicateTransactionException(
                        "clearing batch already stored: " + result.batchId());
            }
            throw exception;
        }
    }

    private static void insertInstructions(Connection connection, ClearingResult result,
                                          List<ClearingInstruction> instructions) throws SQLException {
        String sql = "INSERT INTO clearing_instruction (batch_id, sequence, instruction_id,"
                + " debtor_bank, creditor_bank, amount, currency, reference, value_date)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int sequence = 0;
            for (ClearingInstruction instruction : instructions) {
                sequence++;
                statement.setString(1, result.batchId());
                statement.setInt(2, sequence);
                statement.setString(3, instruction.id());
                statement.setString(4, instruction.debtorBank().value());
                statement.setString(5, instruction.creditorBank().value());
                statement.setString(6, SqliteCodec.amount(instruction.amount()));
                statement.setString(7, instruction.amount().currency());
                statement.setString(8, instruction.reference());
                statement.setString(9, SqliteCodec.date(instruction.valueDate()));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void insertNetPositions(Connection connection, ClearingResult result)
            throws SQLException {
        String sql = "INSERT INTO clearing_net_position (batch_id, bank_id, amount, currency)"
                + " VALUES (?, ?, ?, ?)";
        List<Map.Entry<BankId, com.banking.clearing.common.money.Money>> positions =
                new ArrayList<>(result.netPositions().entrySet());
        positions.sort(Comparator.comparing(entry -> entry.getKey().value()));
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Map.Entry<BankId, com.banking.clearing.common.money.Money> entry : positions) {
                statement.setString(1, result.batchId());
                statement.setString(2, entry.getKey().value());
                statement.setString(3, SqliteCodec.amount(entry.getValue()));
                statement.setString(4, entry.getValue().currency());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void insertSettlementInstructions(Connection connection, ClearingResult result)
            throws SQLException {
        String sql = "INSERT INTO clearing_settlement_instruction (batch_id, sequence, instruction_id,"
                + " debtor_bank, creditor_bank, amount, currency, value_date)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int sequence = 0;
            for (SettlementInstruction instruction : result.settlementInstructions()) {
                sequence++;
                statement.setString(1, result.batchId());
                statement.setInt(2, sequence);
                statement.setString(3, instruction.id());
                statement.setString(4, instruction.debtorBank().value());
                statement.setString(5, instruction.creditorBank().value());
                statement.setString(6, SqliteCodec.amount(instruction.amount()));
                statement.setString(7, instruction.amount().currency());
                statement.setString(8, SqliteCodec.date(instruction.valueDate()));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }
}