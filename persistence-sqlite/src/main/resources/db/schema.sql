-- SQLite 模式：金额统一用 TEXT 保存两位小数的十进制字符串，避免浮点误差。
-- 时间统一 ISO-8601 文本（Instant.toString / LocalDate.toString）。

CREATE TABLE IF NOT EXISTS ledger_account (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL,
    account_type TEXT NOT NULL,
    bank_id      TEXT NOT NULL,
    branch_id    TEXT NOT NULL,
    currency     TEXT NOT NULL,
    opened_at    TEXT NOT NULL,
    debit_total  TEXT NOT NULL,
    credit_total TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS journal_entry (
    transaction_id TEXT PRIMARY KEY,
    description    TEXT NOT NULL,
    posted_at      TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS posting (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    transaction_id TEXT NOT NULL REFERENCES journal_entry(transaction_id),
    sequence       INTEGER NOT NULL,
    account_id     TEXT NOT NULL REFERENCES ledger_account(id),
    direction      TEXT NOT NULL,
    amount         TEXT NOT NULL,
    currency       TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_posting_transaction ON posting(transaction_id);
CREATE INDEX IF NOT EXISTS idx_posting_account ON posting(account_id);

CREATE TABLE IF NOT EXISTS settlement_account (
    bank_id   TEXT PRIMARY KEY,
    currency  TEXT NOT NULL,
    balance   TEXT NOT NULL,
    reserved  TEXT NOT NULL,
    opened_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS settlement_transfer (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    kind        TEXT NOT NULL,
    from_bank   TEXT NOT NULL,
    to_bank     TEXT NOT NULL,
    amount      TEXT NOT NULL,
    currency    TEXT NOT NULL,
    batch_id    TEXT,
    occurred_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_settlement_transfer_time ON settlement_transfer(occurred_at);

CREATE TABLE IF NOT EXISTS settlement_position (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    kind        TEXT NOT NULL,
    batch_id    TEXT,
    bank_id     TEXT NOT NULL,
    amount      TEXT NOT NULL,
    currency    TEXT NOT NULL,
    occurred_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS clearing_batch (
    batch_id                  TEXT PRIMARY KEY,
    currency                  TEXT NOT NULL,
    gross_amount              TEXT NOT NULL,
    instruction_count         INTEGER NOT NULL,
    settlement_transfer_count INTEGER NOT NULL,
    cleared_at                TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS clearing_instruction (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id       TEXT NOT NULL REFERENCES clearing_batch(batch_id),
    sequence       INTEGER NOT NULL,
    instruction_id TEXT NOT NULL,
    debtor_bank    TEXT NOT NULL,
    creditor_bank  TEXT NOT NULL,
    amount         TEXT NOT NULL,
    currency       TEXT NOT NULL,
    reference      TEXT,
    value_date     TEXT
);

CREATE INDEX IF NOT EXISTS idx_clearing_instruction_batch ON clearing_instruction(batch_id);

CREATE TABLE IF NOT EXISTS clearing_net_position (
    id       INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id TEXT NOT NULL REFERENCES clearing_batch(batch_id),
    bank_id  TEXT NOT NULL,
    amount   TEXT NOT NULL,
    currency TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS clearing_settlement_instruction (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id       TEXT NOT NULL REFERENCES clearing_batch(batch_id),
    sequence       INTEGER NOT NULL,
    instruction_id TEXT NOT NULL,
    debtor_bank    TEXT NOT NULL,
    creditor_bank  TEXT NOT NULL,
    amount         TEXT NOT NULL,
    currency       TEXT NOT NULL,
    value_date     TEXT
);

CREATE INDEX IF NOT EXISTS idx_clearing_settlement_batch
    ON clearing_settlement_instruction(batch_id);