# 测试说明

## 1. 测试目标

本项目测试重点覆盖：

- 金额精度与币种校验。
- BIN、CNAPS、SWIFT BIC、支行目录查询。
- 复式记账平衡、余额方向、透支拒绝、事务幂等。
- 路由优先级：行内、RTGS、DNS、卡、跨境。
- 行内转账与支行内部往来。
- 双边/多边轧差、最少划拨、循环支付零划拨。
- 清算账户余额、冻结、RTGS/DNS 结算。
- 流动性头寸与缺口。
- 对账差异分类。
- 跨模块端到端流程。

---

## 2. 测试分层

```text
┌─────────────────────────────────────────────┐
│ 端到端集成测试（integration-tests）           │
│ 跨行 RTGS/DNS、清分结算、对账、路由目录       │
├─────────────────────────────────────────────┤
│ 模块单元测试（各模块 src/test）               │
│ 金额、目录、账务、路由、清分、结算、对账       │
└─────────────────────────────────────────────┘
```

当前共 **58** 个 JUnit 5 测试方法，全部随 `mvn test` / `mvn verify` 执行。

| 模块 | 测试类 | 覆盖点 |
| --- | --- | --- |
| `platform-common` | `MoneyTest` | 精度、币种、负数净头寸 |
| `platform-common` | `ClearingConfigTest` | UTF-8 读取、缺失键报错、外部文件覆盖、非法金额 |
| `bank-directory` | `BankDirectoryTest` | BIN 最长匹配、CNAPS、BIC、支行、按配置装配 |
| `ledger-engine` | `InMemoryLedgerTest` | 借贷平衡、幂等、余额不足、透支 |
| `payment-routing-engine` | `PaymentRoutingEngineTest` | 行内、RTGS、DNS、卡、跨境 |
| `intra-bank-transfer` | `IntraBankTransferServiceTest` | 行内转账、跨行拒绝 |
| `inter-branch-accounting` | `InterBranchAccountingServiceTest` | 应收/应付、支行头寸 |
| `clearing-engine` | `ClearingEngineTest` | 双边、多边、9→2、循环支付 |
| `settlement-account` | `SettlementAccountBookTest` | 划拨、流动性、批量、冻结 |
| `settlement-engine` | `SettlementEngineTest` | RTGS、DNS、流动性不足 |
| `liquidity-management` | `LiquidityManagementServiceTest` | 头寸、缺口、冻结 |
| `reconciliation-engine` | `ReconciliationServiceTest` | 匹配、缺失、金额不一致 |
| `interbank-transfer` | `InterbankTransferServiceTest` | RTGS、DNS、同银行拒绝 |
| `cross-border-transfer` | `CrossBorderTransferServiceTest` | CIPS、SWIFT |
| `persistence-sqlite` | `SqliteLedgerTest` / `SqliteSettlementAccountBookTest` / `ClearingRepositoryTest` | 事务落账、幂等拒绝、重开库仍可读、清分批次与流水落库 |
| `simulators` | `SimulationContextTest` | 按配置装配目录、支行与清算账户 |
| `integration-tests` | `*IntegrationTest` | 端到端 5 个场景 |

---

## 3. 运行方式

```bash
# 全量构建 + 测试
mvn -B verify

# 只运行测试
mvn -B test

# 运行单个模块
mvn -B -pl clearing-engine -am test

# 运行单个测试类
mvn -B -pl integration-tests -am test -Dtest=InterbankSettlementIntegrationTest

# 跳过测试（仅编译）
mvn -B -DskipTests package
```

测试报告位置：

```text
<module>/target/surefire-reports/
```

GitHub Actions 会将所有模块的 Surefire 报告上传为 `surefire-reports` artifact。

---

## 4. 关键测试场景

### 4.1 金额精度

```java
assertEquals(Money.cny("15.15"), Money.cny("10.10").add(Money.cny("5.05")));
assertThrows(ArithmeticException.class, () -> Money.cny("1.005"));
```

### 4.2 借贷平衡与幂等

```java
JournalEntry entry = JournalEntry.of(txId, "transfer", List.of(
        LedgerPosting.debit(alice, Money.cny("300.00")),
        LedgerPosting.credit(bob, Money.cny("300.00"))));
ledger.post(entry);
assertThrows(DuplicateTransactionException.class, () -> ledger.post(entry));
```

### 4.3 9 笔支付轧差为 2 笔

```java
ClearingResult result = engine.clearMultilateral("BATCH-1", nineInstructions);
assertEquals(2, result.settlementTransferCount());
assertEquals(Money.cny("80.00"), result.totalSettlementAmount());
```

### 4.4 跨行 RTGS + DNS

```java
InterbankPaymentReceipt rtgs = service.pay(...);       // SETTLED
InterbankPaymentReceipt dns = service.pay(...);        // PENDING
DnsBatchResult batch = service.flushDns("DNS-1");      // SETTLED
```

### 4.5 对账差异

```java
ReconciliationReport report = service.reconcile("BATCH-1", internal, external);
assertEquals(1, report.byStatus(MatchStatus.AMOUNT_MISMATCH).size());
assertFalse(report.balanced());
```

---

## 5. 测试数据

- 机构：ICBC、ABC、BOC、CCB、BOCOM、CMB、PBOC。
- BIN：622202、622848、621661、622700、622260、622588。
- 支行：工行北京/上海、建行北京/上海、中行北京、农行北京。
- 清算账户：ICBC 100 万、CCB 200 万、BOC 200 万、ABC 150 万。
- 客户账户金额均为演示数据。

测试不依赖网络、数据库、系统时钟或外部服务，可在 CI 与本地稳定运行。

---

## 6. 新增测试指南

1. **值对象/规则**：放在对应模块 `src/test/java`，使用 JUnit 5。
2. **跨模块流程**：放在 `integration-tests`，优先复用 `SimulationContext`。
3. **失败路径**：至少覆盖余额不足、币种不一致、重复事务、路由失败。
4. **确定性**：不要依赖当前时间、随机数、网络。
5. **可读性**：测试方法名描述业务行为，例如 `reducesNineInstructionsToTwoSettlementTransfers`。
6. **断言业务结果**：优先断言余额、状态、笔数、净头寸，而不是内部实现细节。

---

## 7. CI

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml)：

```yaml
- uses: actions/setup-java@v4
  with:
    distribution: temurin
    java-version: '17'
    cache: maven
- run: mvn -B -ntp verify
```

CI 通过标准：所有模块编译成功、58 个测试全部通过、构建退出码为 0。

---

## 8. 后续增强

- 引入 JaCoCo 生成覆盖率报告。
- 增加属性测试（金额、轧差不变量）。
- 增加并发测试（同账户并发扣款、批次并发结算）。
- 增加故障注入测试（见 [chaos-tests](../chaos-tests/README.md)）。
- 增加性能基准（见 [benchmark](../benchmark/README.md)）。
- 增加 Testcontainers + 数据库集成测试。


