package com.banking.clearing.persistence;

import com.banking.clearing.common.error.ConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * SQLite 连接与模式管理。
 *
 * <p>一个实例持有单一连接，所有写操作通过 {@link #transaction} 串行执行；
 * 金额以两位小数的 TEXT 保存，避免 REAL 的精度问题。</p>
 */
public final class SqliteDatabase implements AutoCloseable {

    private static final String SCHEMA_RESOURCE = "db/schema.sql";

    private static final List<String> TABLES = List.of(
            "clearing_settlement_instruction",
            "clearing_net_position",
            "clearing_instruction",
            "clearing_batch",
            "settlement_position",
            "settlement_transfer",
            "settlement_account",
            "posting",
            "journal_entry",
            "ledger_account");

    private final Connection connection;
    private final Path path;

    private SqliteDatabase(Connection connection, Path path) {
        this.connection = connection;
        this.path = path;
    }

    /**
     * 打开（必要时创建）数据库文件。
     *
     * @param path     数据库文件路径，父目录不存在时自动创建
     * @param recreate true 表示先删除已有业务表再重建，用于重新开始一轮演示
     */
    public static SqliteDatabase open(Path path, boolean recreate) {
        Path absolute = path.toAbsolutePath().normalize();
        try {
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Connection connection = DriverManager.getConnection("jdbc:sqlite:" + absolute);
            connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            SqliteDatabase database = new SqliteDatabase(connection, absolute);
            if (recreate) {
                database.dropTables();
            }
            database.createSchema();
            return database;
        } catch (SQLException exception) {
            throw new ConfigurationException("cannot open sqlite database: " + absolute, exception);
        } catch (IOException exception) {
            throw new ConfigurationException("cannot create database directory: " + absolute, exception);
        }
    }

    private void createSchema() {
        String sql = readSchema();
        try (Statement statement = connection.createStatement()) {
            for (String part : sql.split(";")) {
                String ddl = part.strip();
                if (!ddl.isEmpty()) {
                    statement.execute(ddl);
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to create sqlite schema: " + exception.getMessage(),
                    exception);
        }
    }

    private void dropTables() {
        try (Statement statement = connection.createStatement()) {
            for (String table : TABLES) {
                statement.execute("DROP TABLE IF EXISTS " + table);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to reset sqlite schema: " + exception.getMessage(),
                    exception);
        }
    }

    private static String readSchema() {
        try (InputStream stream = SqliteDatabase.class.getClassLoader()
                .getResourceAsStream(SCHEMA_RESOURCE)) {
            if (stream == null) {
                throw new ConfigurationException("sqlite schema resource not found: " + SCHEMA_RESOURCE);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ConfigurationException("failed to read sqlite schema: " + SCHEMA_RESOURCE, exception);
        }
    }

    /** 在单个事务中执行写操作，出现任何异常整体回滚。 */
    public synchronized <T> T transaction(SqlRunner<T> body) {
        try {
            connection.setAutoCommit(false);
            T result;
            try {
                result = body.run(connection);
            } catch (SQLException exception) {
                connection.rollback();
                throw new IllegalStateException("sqlite statement failed: " + exception.getMessage(),
                        exception);
            } catch (RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
            connection.commit();
            return result;
        } catch (SQLException exception) {
            throw new IllegalStateException("sqlite transaction failed: " + exception.getMessage(),
                    exception);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
                // 连接即将关闭时恢复自动提交失败无需处理
            }
        }
    }

    /** 唯一约束冲突（SQLite SQLITE_CONSTRAINT）。 */
    public static boolean isConstraintViolation(SQLException exception) {
        return exception.getErrorCode() == 19
                || (exception.getMessage() != null
                && exception.getMessage().contains("UNIQUE constraint failed"));
    }

    /** 只读查询，复用同一连接。 */
    public synchronized <T> T read(SqlRunner<T> body) {
        try {
            return body.run(connection);
        } catch (SQLException exception) {
            throw new IllegalStateException("sqlite query failed: " + exception.getMessage(), exception);
        }
    }

    public Path path() {
        return path;
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException exception) {
            throw new IllegalStateException("failed to close sqlite database: " + path, exception);
        }
    }

    /** 允许抛出 SQLException 的操作。 */
    @FunctionalInterface
    public interface SqlRunner<T> {
        T run(Connection connection) throws SQLException;
    }
}
