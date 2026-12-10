# 总体架构

## 1. 目标与范围

### 1.1 目标

本项目用可运行、可测试的 Java 代码演示银行内部及跨行支付清算的核心工程结构：

- 以复式记账和会计不变量保证账务正确。
- 以机构目录和路由规则决定支付通道。
- 以双边/多边轧差减少实际资金划拨。
- 以 RTGS / DNS 两种方式完成银行间最终结算。
- 以幂等、补偿、对账和审计设计讨论生产级一致性。
- 提供央行、商业银行、银联、网联、CIPS 模拟器，便于端到端演练。

### 1.2 非目标

- 不连接人民银行、银联、网联、CIPS、SWIFT 的真实网络。
- 不复刻真实监管报送、反洗钱、制裁名单、密钥体系与灾备体系。
- 不实现完整的核心银行系统（存款、贷款、卡、理财、信贷等）。
- 不提供生产级高可用、分布式事务与容灾部署。

---

## 2. 系统上下文

```mermaid
flowchart LR
    Customer[客户] -->|发起转账/消费| Channel[渠道系统]
    Channel --> Intra[行内支付]
    Channel --> Inter[跨行支付]
    Channel --> Card[卡交易]
    Channel --> Cross[跨境支付]

    Intra --> Ledger[账务引擎]
    Inter --> Route[支付路由]
    Inter --> Clearing[清分引擎]
    Clearing --> Settlement[结算引擎]
    Settlement --> PBOC[央行清算账户]
    Card --> BIN[BIN 目录]
    Card --> UnionPay[银联模拟器]
    Cross --> CIPS[CIPS 模拟器]
    Cross --> SWIFT[SWIFT 报文模拟]

    Route --> Directory[机构目录]
    Directory --> BIN
    Directory --> CNAPS[CNAPS 联行号]
    Directory --> BIC[SWIFT BIC]
    Directory --> Branch[支行目录]

    Settlement --> Recon[对账引擎]
    Ledger --> Recon
    Clearing --> Recon
```

---

## 3. 分层架构

```text
┌──────────────────────────────────────────────────────────────┐
│ 接入与仿真层                                                  │
│ simulators / integration-tests / demo                         │
├──────────────────────────────────────────────────────────────┤
│ 业务编排层                                                    │
│ intra-bank-transfer / inter-branch-accounting                 │
│ interbank-transfer / cross-border-transfer                    │
│ payment-routing-engine / clearing-engine / settlement-engine  │
├──────────────────────────────────────────────────────────────┤
│ 领域能力层                                                    │
│ bank-directory / ledger-engine / settlement-account           │
│ liquidity-management / reconciliation-engine                  │
├──────────────────────────────────────────────────────────────┤
│ 基础类型层                                                    │
│ platform-common: Money / IDs / AccountType / Exceptions       │
└──────────────────────────────────────────────────────────────┘
```

依赖只能自上而下。基础类型不依赖任何业务模块；账务引擎不依赖路由或清算；
清算引擎只负责头寸计算，不直接操作央行账户；结算引擎负责账户资金划拨。

---

## 4. 模块职责

| 模块 | 职责 | 关键类 | 主要依赖 |
| --- | --- | --- | --- |
| `platform-common` | 金额、ID、会计科目、异常 | `Money`、`AccountId`、`AccountType` | 无 |
| `bank-directory` | 银行、BIN、CNAPS、BIC、支行 | `BinRegistry`、`CnapsDirectory`、`BranchDirectory` | `platform-common` |
| `ledger-engine` | 复式记账、凭证、余额、幂等 | `InMemoryLedger`、`JournalEntry`、`LedgerAccount` | `platform-common` |
| `payment-routing-engine` | 行内/跨行/卡/跨境路由 | `PaymentRoutingEngine`、`RouteDecision` | `platform-common`、`bank-directory` |
| `intra-bank-transfer` | 行内转账 | `IntraBankTransferService` | `ledger-engine` |
| `inter-branch-accounting` | 支行内部往来 | `InterBranchAccountingService` | `ledger-engine` |
| `clearing-engine` | 双边/多边轧差、最少划拨 | `ClearingEngine`、`GreedySettlementPlanner` | `platform-common` |
| `settlement-account` | 央行清算账户、准备金冻结 | `SettlementAccountBook` | `platform-common` |
| `settlement-engine` | RTGS、DNS 结算 | `SettlementEngine`、`RtgsSettlementEngine` | `clearing-engine`、`settlement-account` |
| `liquidity-management` | 流动性头寸与缺口 | `LiquidityManagementService` | `settlement-account` |
| `reconciliation-engine` | 对账与差异分类 | `ReconciliationService` | `platform-common` |
| `interbank-transfer` | 跨行支付编排、补偿 | `InterbankTransferService` | 路由、账务、清分、结算 |
| `cross-border-transfer` | CIPS / SWIFT 受理 | `CrossBorderTransferService` | `payment-routing-engine` |
| `persistence-sqlite` | SQLite 账务、清算账户与清分结果持久化 | `SqliteLedger`、`SqliteSettlementAccountBook`、`ClearingRepository` | `ledger-engine`、`settlement-account`、`clearing-engine` |
| `simulators` | 端到端演示与各类模拟器 | `SimulationContext`、`DemoApplication` | 全部业务模块 |
| `integration-tests` | 跨模块端到端测试 | `*IntegrationTest` | `simulators`、JUnit |

---

## 5. 运行时视图

当前实现为单 JVM、内存态的模块化单体：

```text
SimulationContext
├── BankDirectory / BinRegistry / CnapsDirectory / SwiftBicDirectory / BranchDirectory
├── InMemoryLedger
├── SettlementAccountBook
├── PaymentRoutingEngine
├── ClearingEngine
├── SettlementEngine
├── IntraBankTransferService
├── InterBranchAccountingService
├── InterbankTransferService
├── LiquidityManagementService
├── ReconciliationService
└── CrossBorderTransferService
```

关键运行时约束：

- 账务写入由 `InMemoryLedger` 的单一写锁串行化，保证凭证原子性。
- 清算账户资金划拨由 `SettlementAccountBook` 的单一锁串行化。
- `InterbankTransferService` 对支付编排方法加锁，避免同一 JVM 内重复处理。
- DNS 批次在内存中排队；RTGS 立即结算。
- 所有金额使用不可变 `Money`，避免共享可变金额对象。

---

## 6. 关键数据流

### 6.1 行内转账

```mermaid
sequenceDiagram
    participant C as 客户/渠道
    participant S as IntraBankTransferService
    participant L as Ledger
    C->>S: TransferCommand
    S->>L: 查询付款/收款账户
    S->>S: 校验同一法人、币种
    S->>L: post(借付款人 / 贷收款人)
    L-->>S: 落账成功
    S-->>C: TransferReceipt
```

### 6.2 支行内部往来

```mermaid
sequenceDiagram
    participant S as InterBranchAccountingService
    participant L as Ledger
    S->>L: 查询客户与支行
    S->>L: ensure 行内往来-应付(付款支行)
    S->>L: ensure 行内往来-应收(收款支行)
    S->>L: post(借客户 / 贷应付 / 借应收 / 贷客户)
    L-->>S: 落账成功
```

### 6.3 跨行 RTGS

```mermaid
sequenceDiagram
    participant P as InterbankTransferService
    participant R as PaymentRoutingEngine
    participant L as Ledger
    participant A as SettlementAccountBook
    C->>P: InterbankPaymentCommand
    P->>R: route()
    R-->>P: INTERBANK_RTGS
    P->>L: post(客户/存放央行款项)
    P->>A: transfer(付款行, 收款行)
    P-->>C: SETTLED receipt
```

### 6.4 跨行 DNS

```mermaid
sequenceDiagram
    participant P as InterbankTransferService
    participant Q as Pending Batch
    participant C as ClearingEngine
    participant A as SettlementAccountBook
    participant L as Ledger
    P->>Q: 入队 + 冻结客户可用资金
    Note over P,Q: 日间多笔支付
    P->>C: clearMultilateral(batch)
    C-->>P: ClearingResult + SettlementInstruction
    P->>A: settleNetPositions()
    P->>L: 逐笔跨行账务
    P-->>P: 释放冻结
```

---

## 7. 数据所有权

| 数据 | 所有者 | 说明 |
| --- | --- | --- |
| 银行/支行/BIN/CNAPS/BIC | `bank-directory` | 主数据，低变更、高读取 |
| 客户账户与分录 | `ledger-engine` | 账务事实来源 |
| 清算批次与净头寸 | `clearing-engine` | 按日/批次生成 |
| 央行清算账户 | `settlement-account` | 最终资金头寸 |
| 结算回执 | `settlement-engine` | 资金已划拨证明 |
| 对账结果 | `reconciliation-engine` | 差异处理依据 |

生产系统中，账务、清算、结算往往分属不同服务或系统，需要通过可靠消息、
幂等接口、对账文件与差错处理流程协同。详见 [一致性设计](consistency-design.md)。

---

## 8. 质量属性

| 属性 | 当前实现 | 生产演进 |
| --- | --- | --- |
| 正确性 | 复式记账、金额精度、余额校验、测试 | 总账试算平衡、日终勾稽、审计 |
| 一致性 | 单 JVM 锁、幂等事务号、补偿分录 | 数据库事务、Outbox/Inbox、Saga、分布式锁 |
| 性能 | 内存结构，适合演示 | 分库分表、批量清算、缓存、异步化 |
| 可用性 | 单进程 | 多活、主备、灾备、限流降级 |
| 可审计 | 分录与回执 | 不可篡改审计日志、操作留痕、监管报送 |
| 可扩展 | 路由/结算策略接口化 | 插件化通道、规则引擎、灰度发布 |
| 安全性 | 无真实密钥与网络 | 国密/TLS、签名验签、权限、密钥轮换 |

---

## 9. 技术选型

- **Java 17**：record、switch expression、现代集合 API。
- **Maven 多模块**：依赖边界清晰，便于拆分服务。
- **JUnit 5**：单元测试与集成测试统一。
- **BigDecimal**：金融金额计算，固定两位小数。
- **无第三方运行时依赖**：核心模块保持轻量，便于审计与教学。
- **GitHub Actions**：每次 push/PR 执行 `mvn verify`。

---

## 10. 演进路线

1. **持久化**：将内存仓储替换为关系数据库，增加乐观锁与事务。
2. **消息化**：接入 Kafka/RocketMQ，使用 Outbox/Inbox 实现最终一致。
3. **服务拆分**：账务、清算、结算、对账、目录独立部署。
4. **规则化路由**：引入规则引擎，支持时段、限额、参与者状态、通道成本。
5. **生产级结算**：排队、日间透支、抵押品、流动性节约算法（LSM）。
6. **可观测性**：指标、链路追踪、审计日志、业务监控大盘。
7. **混沌与压测**：故障注入、幂等重放、清算峰值与日终批处理压测。

详见 [概要设计](high-level-design.md)、[详细设计](detailed-design.md)、
[数据库设计](database-design.md)。
