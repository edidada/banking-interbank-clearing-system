# 数据库设计

本文分两部分：

- **当前可运行实现**：演示程序使用 SQLite（`persistence-sqlite` 模块），表结构见第 0 节；
- **生产化演进建议**：以 PostgreSQL 语法给出的完整模型（第 1 节起），说明持久化边界、约束、索引和事务模式。

单元测试仍使用 `InMemoryLedger` / `InMemorySettlementAccountBook`，不依赖数据库文件。

---

## 0. 当前实现：SQLite 模式

| 项目 | 说明 |
| --- | --- |
| 模块 | `persistence-sqlite`（依赖 `sqlite-jdbc`，原生 JDBC，无 ORM） |
| 文件 | `db.path` 配置，默认 `data/clearing.db`（相对启动目录）；仓库内为一次完整演示后的数据快照 |
| 建表 | 启动时执行 `db/schema.sql`（`CREATE TABLE IF NOT EXISTS`） |
| 重跑 | `db.recreate=true` 先 DROP 业务表再重建；默认 false，保留历史 |
| 金额 | `TEXT` 保存两位小数（如 `"990000.00"`），不使用 REAL，避免二进制浮点误差 |
| 时间 | ISO-8601 文本（`Instant.toString()`、`LocalDate.toString()`） |
| 幂等 | 账户号、交易号、批次号作为主键；重复写入抛 `DuplicateTransactionException` |
| 事务 | 单个凭证的 journal + posting + 余额更新在同一 JDBC 事务内提交 |

表清单：

| 表 | 内容 |
| --- | --- |
| `ledger_account` | 账户主数据 + 借贷累计（余额由累计重算） |
| `journal_entry` | 凭证主表，交易号主键 |
| `posting` | 分录明细，按 `sequence` 排序 |
| `settlement_account` | 央行清算账户余额与冻结准备金 |
| `settlement_transfer` | RTGS 逐笔划拨流水（含 from/to） |
| `settlement_position` | DNS 净额结算中每家银行的净头寸应用记录 |
| `clearing_batch` | 清分批次汇总（全额、笔数、划拨笔数） |
| `clearing_instruction` | 参与清分的原始支付指令 |
| `clearing_net_position` | 轧差后的净头寸（正收负付） |
| `clearing_settlement_instruction` | 轧差后生成的最终划拨指令 |

与后面生产模型的差异：没有审计日志、按日分区、乐观锁 `version`、机构/BIN 主数据表；
这些在原型里由配置文件与内存目录承担，生产化时再落库。

---

## 1. 设计原则

- **账务事实不可变**：`journal_entry`、`posting` 只追加，不更新、不删除。
- **账户余额可重建**：余额可由分录重算；账户表保存汇总值用于高性能查询。
- **金额精确**：统一 `numeric(19,2)`，禁止 `float/double`。
- **幂等**：业务事务号、批次号、指令号均有唯一约束。
- **可审计**：关键操作写入 `audit_log`，保留操作者、请求号、前后状态。
- **可分区**：分录、清算指令、结算流水按业务日期分区。
- **乐观锁**：账户余额更新使用 `version` 字段防止并发覆盖。

---

## 2. 实体关系

```mermaid
erDiagram
    BANK ||--o{ BRANCH : has
    BANK ||--o{ BIN_RANGE : issues
    BANK ||--o{ CNAPS_CODE : owns
    BANK ||--o{ SWIFT_BIC : owns
    BANK ||--o{ ACCOUNT : owns
    BRANCH ||--o{ ACCOUNT : contains
    ACCOUNT ||--o{ POSTING : has
    JOURNAL_ENTRY ||--o{ POSTING : contains
    CLEARING_BATCH ||--o{ CLEARING_INSTRUCTION : contains
    CLEARING_BATCH ||--o{ NET_POSITION : produces
    CLEARING_BATCH ||--o{ SETTLEMENT_INSTRUCTION : produces
    SETTLEMENT_INSTRUCTION ||--o{ SETTLEMENT_ENTRY : settles
    BANK ||--|| SETTLEMENT_ACCOUNT : holds
    RECONCILIATION_BATCH ||--o{ RECONCILIATION_ITEM : contains
```

---

## 3. 主数据表

### 3.1 银行机构

```sql
CREATE TABLE bank (
    id              varchar(16)  PRIMARY KEY,
    name            varchar(128) NOT NULL,
    short_name      varchar(64)  NOT NULL,
    cnaps_category  char(3)      NOT NULL,
    bic             varchar(11),
    status          varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_bank_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    CONSTRAINT ck_bank_cnaps_category CHECK (cnaps_category ~ '^[0-9]{3}$')
);
```

### 3.2 支行

```sql
CREATE TABLE branch (
    id          varchar(32) PRIMARY KEY,
    bank_id     varchar(16) NOT NULL REFERENCES bank(id),
    name        varchar(128) NOT NULL,
    cnaps_code  char(12)    NOT NULL,
    bic         varchar(11),
    status      varchar(16) NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_branch_cnaps UNIQUE (cnaps_code)
);

CREATE INDEX idx_branch_bank ON branch(bank_id);
```

### 3.3 CNAPS 联行号

```sql
CREATE TABLE cnaps_code (
    code            char(12) PRIMARY KEY,
    bank_category   char(3)  NOT NULL,
    region_code     char(4)  NOT NULL,
    branch_code     char(4)  NOT NULL,
    check_digit     char(1)  NOT NULL,
    bank_id         varchar(16) NOT NULL REFERENCES bank(id),
    branch_id       varchar(32) REFERENCES branch(id),
    effective_from  date     NOT NULL DEFAULT CURRENT_DATE,
    effective_to    date,
    status          varchar(16) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT ck_cnaps_code CHECK (code ~ '^[0-9]{12}$')
);

CREATE INDEX idx_cnaps_bank ON cnaps_code(bank_id);
```

### 3.4 SWIFT BIC

```sql
CREATE TABLE swift_bic (
    bic         varchar(11) PRIMARY KEY,
    bank_id     varchar(16) NOT NULL REFERENCES bank(id),
    branch_id   varchar(32) REFERENCES branch(id),
    country     char(2)     NOT NULL,
    status      varchar(16) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT ck_bic_length CHECK (length(bic) IN (8, 11))
);
```

### 3.5 卡 BIN 区间

```sql
CREATE TABLE bin_range (
    id              bigserial PRIMARY KEY,
    range_from      varchar(8) NOT NULL,
    range_to        varchar(8) NOT NULL,
    issuer_bank_id  varchar(16) NOT NULL REFERENCES bank(id),
    card_type       varchar(16) NOT NULL,
    country         char(2) NOT NULL DEFAULT 'CN',
    priority        integer NOT NULL DEFAULT 0,
    effective_from  date NOT NULL DEFAULT CURRENT_DATE,
    effective_to    date,
    status          varchar(16) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT ck_bin_digits CHECK (range_from ~ '^[0-9]{6,8}$' AND range_to ~ '^[0-9]{6,8}$'),
    CONSTRAINT ck_bin_same_length CHECK (length(range_from) = length(range_to)),
    CONSTRAINT ck_bin_order CHECK (range_from <= range_to),
    CONSTRAINT ck_bin_card_type CHECK (card_type IN ('DEBIT', 'CREDIT', 'PREPAID', 'UNKNOWN'))
);

CREATE INDEX idx_bin_range_lookup ON bin_range(range_from, range_to, status);
CREATE INDEX idx_bin_issuer ON bin_range(issuer_bank_id);
```

---

## 4. 账务表

### 4.1 账户

```sql
CREATE TABLE account (
    id              varchar(64) PRIMARY KEY,
    name            varchar(128) NOT NULL,
    account_type    varchar(32) NOT NULL,
    normal_balance  varchar(8)  NOT NULL,
    bank_id         varchar(16) NOT NULL REFERENCES bank(id),
    branch_id       varchar(32) NOT NULL REFERENCES branch(id),
    currency        char(3)     NOT NULL,
    debit_total     numeric(19,2) NOT NULL DEFAULT 0,
    credit_total    numeric(19,2) NOT NULL DEFAULT 0,
    overdraft_limit numeric(19,2) NOT NULL DEFAULT 0,
    version         bigint      NOT NULL DEFAULT 0,
    status          varchar(16) NOT NULL DEFAULT 'ACTIVE',
    opened_at       timestamptz NOT NULL DEFAULT now(),
    closed_at       timestamptz,
    CONSTRAINT ck_account_type CHECK (account_type IN (
        'CUSTOMER_DEPOSIT', 'CENTRAL_BANK_DUE_FROM', 'CENTRAL_BANK_SETTLEMENT',
        'INTERBRANCH_DUE_FROM', 'INTERBRANCH_DUE_TO', 'CLEARING_SUSPENSE',
        'OPENING_EQUITY')),
    CONSTRAINT ck_normal_balance CHECK (normal_balance IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_account_totals CHECK (debit_total >= 0 AND credit_total >= 0)
);

CREATE INDEX idx_account_bank_branch ON account(bank_id, branch_id);
CREATE INDEX idx_account_type ON account(account_type);
```

> 余额不直接存储，而是由 `debit_total/credit_total` 和 `normal_balance` 计算，
> 避免“余额字段与分录不一致”。也可以额外维护物化余额表。

### 4.2 记账凭证

```sql
CREATE TABLE journal_entry (
    transaction_id  varchar(64) PRIMARY KEY,
    description     varchar(512) NOT NULL,
    business_date   date NOT NULL,
    posted_at       timestamptz NOT NULL,
    status          varchar(16) NOT NULL DEFAULT 'POSTED',
    created_by      varchar(64),
    request_id      varchar(64),
    CONSTRAINT ck_journal_status CHECK (status IN ('POSTED', 'REVERSED'))
);

CREATE INDEX idx_journal_business_date ON journal_entry(business_date);
CREATE INDEX idx_journal_posted_at ON journal_entry(posted_at);
```

### 4.3 分录

```sql
CREATE TABLE posting (
    id              bigserial PRIMARY KEY,
    transaction_id  varchar(64) NOT NULL REFERENCES journal_entry(transaction_id),
    account_id      varchar(64) NOT NULL REFERENCES account(id),
    direction       varchar(8)  NOT NULL,
    amount          numeric(19,2) NOT NULL,
    currency        char(3)     NOT NULL,
    description     varchar(512),
    posted_at       timestamptz NOT NULL,
    CONSTRAINT ck_posting_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_posting_amount CHECK (amount > 0)
);

CREATE INDEX idx_posting_account_time ON posting(account_id, posted_at);
CREATE INDEX idx_posting_transaction ON posting(transaction_id);
```

应用层必须保证同一 `transaction_id` 下：

```text
SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END) = 0
```

生产可增加数据库触发器或日终校验任务。

### 4.4 期初/调整

期初余额、冲正、调整均通过正常凭证表达，禁止直接 `UPDATE account` 修改累计数。
冲正凭证使用新的 `transaction_id`，并在描述/扩展字段中引用原事务号。

---

## 5. 清算表

### 5.1 清算批次

```sql
CREATE TABLE clearing_batch (
    batch_id          varchar(64) PRIMARY KEY,
    channel           varchar(32) NOT NULL,
    currency          char(3) NOT NULL,
    business_date     date NOT NULL,
    status            varchar(16) NOT NULL,
    instruction_count integer NOT NULL DEFAULT 0,
    gross_amount      numeric(19,2) NOT NULL DEFAULT 0,
    net_position_json jsonb,
    created_at        timestamptz NOT NULL DEFAULT now(),
    cleared_at        timestamptz,
    settled_at        timestamptz,
    CONSTRAINT ck_batch_status CHECK (status IN (
        'OPEN', 'CLEARING', 'CLEARED', 'SETTLING', 'SETTLED', 'FAILED', 'QUEUED'))
);

CREATE INDEX idx_clearing_batch_date ON clearing_batch(business_date, status);
```

### 5.2 清算指令

```sql
CREATE TABLE clearing_instruction (
    id             varchar(64) PRIMARY KEY,
    batch_id       varchar(64) NOT NULL REFERENCES clearing_batch(batch_id),
    debtor_bank    varchar(16) NOT NULL REFERENCES bank(id),
    creditor_bank  varchar(16) NOT NULL REFERENCES bank(id),
    amount         numeric(19,2) NOT NULL,
    currency       char(3) NOT NULL,
    reference      varchar(64) NOT NULL,
    value_date     date NOT NULL,
    status         varchar(16) NOT NULL DEFAULT 'ACCEPTED',
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_ci_amount CHECK (amount > 0),
    CONSTRAINT ck_ci_banks CHECK (debtor_bank <> creditor_bank),
    CONSTRAINT uq_ci_reference UNIQUE (reference)
);

CREATE INDEX idx_ci_batch ON clearing_instruction(batch_id);
CREATE INDEX idx_ci_banks ON clearing_instruction(debtor_bank, creditor_bank);
```

### 5.3 净头寸

```sql
CREATE TABLE net_position (
    batch_id   varchar(64) NOT NULL REFERENCES clearing_batch(batch_id),
    bank_id    varchar(16) NOT NULL REFERENCES bank(id),
    amount     numeric(19,2) NOT NULL,
    currency   char(3) NOT NULL,
    PRIMARY KEY (batch_id, bank_id)
);
```

约束：同一批次 `SUM(amount) = 0`。

### 5.4 结算指令

```sql
CREATE TABLE settlement_instruction (
    id             varchar(64) PRIMARY KEY,
    batch_id       varchar(64) NOT NULL REFERENCES clearing_batch(batch_id),
    debtor_bank    varchar(16) NOT NULL REFERENCES bank(id),
    creditor_bank  varchar(16) NOT NULL REFERENCES bank(id),
    amount         numeric(19,2) NOT NULL,
    currency       char(3) NOT NULL,
    value_date     date NOT NULL,
    status         varchar(16) NOT NULL DEFAULT 'PENDING',
    created_at     timestamptz NOT NULL DEFAULT now(),
    settled_at     timestamptz,
    CONSTRAINT ck_si_amount CHECK (amount > 0),
    CONSTRAINT ck_si_banks CHECK (debtor_bank <> creditor_bank),
    CONSTRAINT ck_si_status CHECK (status IN ('PENDING', 'SETTLED', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_si_batch ON settlement_instruction(batch_id);
CREATE INDEX idx_si_status ON settlement_instruction(status, value_date);
```

---

## 6. 结算账户表

### 6.1 清算账户

```sql
CREATE TABLE settlement_account (
    bank_id     varchar(16) NOT NULL REFERENCES bank(id),
    currency    char(3) NOT NULL,
    balance     numeric(19,2) NOT NULL DEFAULT 0,
    reserved    numeric(19,2) NOT NULL DEFAULT 0,
    version     bigint NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (bank_id, currency),
    CONSTRAINT ck_settlement_balance CHECK (balance >= 0),
    CONSTRAINT ck_settlement_reserved CHECK (reserved >= 0),
    CONSTRAINT ck_settlement_available CHECK (balance >= reserved)
);
```

可用余额：

```sql
SELECT balance - reserved AS available
FROM settlement_account
WHERE bank_id = :bank AND currency = :currency;
```

### 6.2 结算流水

```sql
CREATE TABLE settlement_entry (
    id              bigserial PRIMARY KEY,
    bank_id         varchar(16) NOT NULL REFERENCES bank(id),
    currency        char(3) NOT NULL,
    instruction_id  varchar(64) REFERENCES settlement_instruction(id),
    direction       varchar(8) NOT NULL,
    amount          numeric(19,2) NOT NULL,
    balance_after   numeric(19,2) NOT NULL,
    business_date   date NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_se_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_se_amount CHECK (amount > 0),
    CONSTRAINT ck_se_balance CHECK (balance_after >= 0)
);

CREATE INDEX idx_se_bank_date ON settlement_entry(bank_id, business_date);
CREATE INDEX idx_se_instruction ON settlement_entry(instruction_id);
```

---

## 7. 对账表

```sql
CREATE TABLE reconciliation_batch (
    id            varchar(64) PRIMARY KEY,
    business_date date NOT NULL,
    source        varchar(32) NOT NULL,
    status        varchar(16) NOT NULL DEFAULT 'OPEN',
    matched_count integer NOT NULL DEFAULT 0,
    unmatched_count integer NOT NULL DEFAULT 0,
    created_at    timestamptz NOT NULL DEFAULT now(),
    completed_at  timestamptz
);

CREATE TABLE reconciliation_item (
    id               bigserial PRIMARY KEY,
    batch_id         varchar(64) NOT NULL REFERENCES reconciliation_batch(id),
    reference        varchar(64) NOT NULL,
    internal_amount  numeric(19,2),
    external_amount  numeric(19,2),
    currency         char(3),
    status           varchar(24) NOT NULL,
    resolution       varchar(256),
    resolved_by      varchar(64),
    resolved_at      timestamptz,
    CONSTRAINT ck_recon_status CHECK (status IN (
        'MATCHED', 'MISSING_EXTERNAL', 'MISSING_INTERNAL', 'AMOUNT_MISMATCH')),
    CONSTRAINT uq_recon_ref UNIQUE (batch_id, reference)
);

CREATE INDEX idx_recon_item_status ON reconciliation_item(batch_id, status);
```

---

## 8. 幂等、事件与审计

### 8.1 幂等记录

```sql
CREATE TABLE idempotency_record (
    idempotency_key varchar(128) PRIMARY KEY,
    request_hash    varchar(64) NOT NULL,
    response_code   integer,
    response_body   jsonb,
    status          varchar(16) NOT NULL DEFAULT 'PROCESSING',
    created_at      timestamptz NOT NULL DEFAULT now(),
    expires_at      timestamptz,
    CONSTRAINT ck_idem_status CHECK (status IN ('PROCESSING', 'COMPLETED', 'FAILED'))
);
```

### 8.2 Outbox

```sql
CREATE TABLE outbox_event (
    id             bigserial PRIMARY KEY,
    aggregate_type varchar(64) NOT NULL,
    aggregate_id   varchar(64) NOT NULL,
    event_type     varchar(64) NOT NULL,
    payload        jsonb NOT NULL,
    status         varchar(16) NOT NULL DEFAULT 'NEW',
    retry_count    integer NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    published_at   timestamptz,
    CONSTRAINT ck_outbox_status CHECK (status IN ('NEW', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_status ON outbox_event(status, created_at);
```

### 8.3 Inbox

```sql
CREATE TABLE inbox_event (
    event_id      varchar(128) PRIMARY KEY,
    consumer      varchar(64) NOT NULL,
    payload_hash  varchar(64) NOT NULL,
    status        varchar(16) NOT NULL DEFAULT 'RECEIVED',
    received_at   timestamptz NOT NULL DEFAULT now(),
    processed_at  timestamptz,
    CONSTRAINT ck_inbox_status CHECK (status IN ('RECEIVED', 'PROCESSED', 'FAILED'))
);
```

### 8.4 审计日志

```sql
CREATE TABLE audit_log (
    id           bigserial PRIMARY KEY,
    actor        varchar(64) NOT NULL,
    action       varchar(64) NOT NULL,
    entity_type  varchar(64) NOT NULL,
    entity_id    varchar(64) NOT NULL,
    request_id   varchar(64),
    before_state jsonb,
    after_state  jsonb,
    created_at   timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_entity ON audit_log(entity_type, entity_id, created_at);
CREATE INDEX idx_audit_actor ON audit_log(actor, created_at);
```

---

## 9. 事务模式

### 9.1 记账事务

```sql
BEGIN;

INSERT INTO journal_entry(transaction_id, description, business_date, posted_at)
VALUES (:tx, :desc, :businessDate, now());

INSERT INTO posting(transaction_id, account_id, direction, amount, currency, posted_at)
VALUES
  (:tx, :payer, 'DEBIT',  :amount, :ccy, now()),
  (:tx, :payee, 'CREDIT', :amount, :ccy, now());

UPDATE account
SET debit_total = debit_total + CASE WHEN id = :payer THEN :amount ELSE 0 END,
    credit_total = credit_total + CASE WHEN id = :payee THEN :amount ELSE 0 END,
    version = version + 1
WHERE id IN (:payer, :payee)
  AND version = :expectedVersion;

-- 检查更新行数；失败则 ROLLBACK
COMMIT;
```

生产建议：

- 使用行锁 `SELECT ... FOR UPDATE` 或乐观锁重试。
- 同一事务内完成凭证、分录、账户汇总和 Outbox 写入。
- 禁止跨库强一致事务，跨服务使用 Saga/Outbox。

### 9.2 DNS 批量结算事务

```sql
BEGIN;
-- 1. 锁定参与行清算账户（按 bank_id 排序避免死锁）
SELECT * FROM settlement_account
WHERE bank_id IN (:banks)
ORDER BY bank_id
FOR UPDATE;

-- 2. 校验所有净付行可用余额
-- 3. 更新余额
UPDATE settlement_account SET balance = balance - :amount, version = version + 1
WHERE bank_id = :debtor;

UPDATE settlement_account SET balance = balance + :amount, version = version + 1
WHERE bank_id = :creditor;

-- 4. 写 settlement_entry / settlement_instruction 状态
-- 5. 写 Outbox
COMMIT;
```

### 9.3 对账事务

对账通常批量读取、分页比对、分批写入 `reconciliation_item`，不锁实时交易表。
差异处理通过独立流程生成调整凭证。

---

## 10. 分区与保留

| 表 | 分区键 | 保留建议 |
| --- | --- | --- |
| `posting` | `posted_at` 月分区 | 按监管要求长期保留，冷热分层 |
| `settlement_entry` | `business_date` 月分区 | 7 年以上 |
| `clearing_instruction` | `value_date` 月分区 | 7 年以上 |
| `audit_log` | `created_at` 月分区 | 按合规要求 |
| `outbox_event` | `created_at` 周分区 | 发布成功后可归档 |
| `reconciliation_item` | `batch_id` 对应业务日期 | 7 年以上 |

---

## 11. 与代码的映射

| 代码类 | 主要表 |
| --- | --- |
| `BankDirectory` / `BranchDirectory` | `bank` / `branch` |
| `BinRegistry` | `bin_range` |
| `CnapsDirectory` | `cnaps_code` |
| `SwiftBicDirectory` | `swift_bic` |
| `LedgerAccount` | `account` |
| `JournalEntry` / `LedgerPosting` | `journal_entry` / `posting` |
| `ClearingInstruction` | `clearing_instruction` |
| `ClearingResult` | `clearing_batch` / `net_position` / `settlement_instruction` |
| `SettlementAccount` | `settlement_account` |
| `SettlementReceipt` | `settlement_entry` / `settlement_instruction` |
| `ReconciliationReport` | `reconciliation_batch` / `reconciliation_item` |

---

## 12. 数据质量校验

日终建议执行：

1. 每个 `transaction_id` 借贷平衡。
2. 账户余额 = 期初 + 本期借贷发生额。
3. 清算批次净头寸合计为零。
4. 结算指令合计与净头寸一致。
5. 清算账户余额与央行对账单一致。
6. 内部流水与外部清算流水对账。
7. 无长期停留在 `PENDING/SETTLING/QUEUED` 的批次。
8. 无重复 `reference`、重复 `transaction_id`。

详见 [一致性设计](consistency-design.md) 与 [账务规则](accounting-rules.md)。
