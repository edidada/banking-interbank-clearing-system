# 详细设计

本文描述核心模块的类结构、接口、关键算法、不变量与异常处理。源码位于各 Maven 模块的
`src/main/java/com/banking/clearing/...`。

---

## 1. 通用约定

### 1.1 包结构

```text
com.banking.clearing
├── common        platform-common
├── directory     bank-directory
├── ledger        ledger-engine
├── routing       payment-routing-engine
├── intrabank     intra-bank-transfer
├── interbranch   inter-branch-accounting
├── engine        clearing-engine
├── settlement.account  settlement-account
├── settlement    settlement-engine
├── liquidity     liquidity-management
├── reconciliation      reconciliation-engine
├── interbank     interbank-transfer
├── crossborder   cross-border-transfer
├── simulator     simulators
└── it            integration-tests
```

### 1.2 命名

- `*Command`：业务输入指令。
- `*Receipt`：业务处理回执。
- `*Result`：批量或计算结果。
- `*Engine` / `*Service`：领域能力或编排服务。
- `*Directory` / `*Registry`：主数据查询。
- `*Book`：账户集合与原子操作边界。

### 1.3 异常

| 异常 | 语义 |
| --- | --- |
| `ValidationException` | 业务规则/参数校验失败 |
| `InsufficientFundsException` | 客户余额或清算流动性不足 |
| `DuplicateTransactionException` | 重复事务号或重复注册 |
| `NotFoundException` | 账户、机构、批次不存在 |
| `IllegalArgumentException` | 构造值对象/凭证时的编程错误 |

业务异常均继承 `BusinessException`，便于统一转换 API 错误码。

---

## 2. `platform-common`

### 2.1 `Money`

```java
public final class Money implements Comparable<Money> {
    public static Money cny(String amount);
    public Money add(Money other);
    public Money subtract(Money other);
    public Money negate();
    public Money abs();
    public boolean isZero();
    public boolean isPositive();
    public boolean isNegative();
    public BigDecimal amount();
    public String currency();
}
```

不变量：

- 固定 2 位小数，超过 2 位小数直接抛 `ArithmeticException`。
- 币种必须为 3 位 ISO 代码，内部转大写。
- 加减必须同币种。
- 允许负数，用于表示净头寸；但记账分录金额必须为正。

### 2.2 标识与科目

- `AccountId`、`BankId`、`BranchId`、`TransactionId`：不可变 record，拒绝空值。
- `BankId` 自动转大写。
- `AccountType` 定义科目名称、正常余额方向、是否允许透支：

| 科目 | 正常余额 | 允许透支 |
| --- | --- | --- |
| `CUSTOMER_DEPOSIT` | 贷 | 否 |
| `CENTRAL_BANK_DUE_FROM` | 借 | 是（演示期初可为负） |
| `CENTRAL_BANK_SETTLEMENT` | 贷 | 否 |
| `INTERBRANCH_DUE_FROM` | 借 | 否 |
| `INTERBRANCH_DUE_TO` | 贷 | 否 |
| `CLEARING_SUSPENSE` | 贷 | 否 |
| `OPENING_EQUITY` | 贷 | 是（演示期初） |

---

## 3. `bank-directory`

### 3.1 `BinEntry` / `BinRegistry`

- `BinEntry`：6-8 位数字区间 `[rangeFrom, rangeTo]`，发卡行、卡类型、国家。
- `BinRegistry`：按区间长度降序排序，最长前缀优先。
- 查询：取卡号前 `rangeLength` 位，与区间做字符串比较（等长数字字符串的字典序等价于数值序）。

```java
Optional<BinEntry> lookup(String cardNumber);
Optional<BankId> resolveIssuer(String cardNumber);
```

设计说明：

- 使用区间而非单一前缀，兼容 `RANGE_FROM/RANGE_TO` 形式的 BIN 数据。
- 当前为线性扫描；生产可替换为 Trie、区间树或内存缓存。
- 卡号先去空格；输入需为 6-19 位数字。

### 3.2 `CnapsCode` / `CnapsDirectory`

`CnapsCode` 校验 12 位数字，并拆分：

```text
bankCategory(0..3) + regionCode(3..7) + branchCode(7..11) + checkDigit(11..12)
```

当前只做结构校验，不实现央行真实校验位算法。

### 3.3 `SwiftBic` / `SwiftBicDirectory`

- 8 位或 11 位：`[A-Z]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?`
- `branchCode()` 对 8 位 BIC 返回 `"XXX"`。
- 目录以 BIC 前 8 位为键，兼容 11 位分行 BIC。

### 3.4 `BranchDirectory`

按 `BranchId`、CNAPS 查询支行；支持按银行列出支行。

默认数据：

| 支行 | 银行 | CNAPS |
| --- | --- | --- |
| ICBC-BJ-001 | 工商银行 | 102100000001 |
| ICBC-SH-001 | 工商银行 | 102200000001 |
| CCB-BJ-001 | 建设银行 | 105100000001 |
| CCB-SH-001 | 建设银行 | 105200000001 |
| BOC-BJ-001 | 中国银行 | 104100000001 |
| ABC-BJ-001 | 农业银行 | 103100000001 |

---

## 4. `ledger-engine`

### 4.1 账户余额模型

`LedgerAccount` 保存借方累计 `debitTotal` 与贷方累计 `creditTotal`，余额按科目方向计算：

```text
借方科目余额 = 借方累计 - 贷方累计
贷方科目余额 = 贷方累计 - 借方累计
```

一笔分录对余额的带符号影响：

```text
借方科目 + 借方分录 → +amount
借方科目 + 贷方分录 → -amount
贷方科目 + 贷方分录 → +amount
贷方科目 + 借方分录 → -amount
```

### 4.2 `JournalEntry`

```java
public record JournalEntry(TransactionId transactionId, String description,
                           List<LedgerPosting> postings, Instant postedAt) {
    public static JournalEntry of(TransactionId transactionId, String description,
                                  List<LedgerPosting> postings);
}
```

构造时校验：

1. 至少一条分录。
2. 每条金额为正。
3. 按币种统计 `借方 - 贷方`，必须全部为零。
4. 事务号、描述、时间非空。

### 4.3 `InMemoryLedger`

```java
public final class InMemoryLedger implements Ledger {
    LedgerAccount openAccount(...);
    void post(JournalEntry entry);
    Money balance(AccountId id);
    List<PostedEntry> entries();
    Optional<JournalEntry> findJournal(TransactionId transactionId);
}
```

`post` 的原子流程：

```text
1. 加写锁
2. 检查 transactionId 是否已存在 → 重复则拒绝
3. 解析所有账户
4. 按账户汇总带符号 delta
5. 对每个账户校验 projected balance 是否允许
6. 应用所有分录、追加明细、登记凭证
7. 释放锁
```

由于先整体校验再应用，任何账户余额不足都不会造成部分记账。

### 4.4 幂等

`TransactionId` 在凭证表中唯一。重复提交直接抛 `DuplicateTransactionException`。
生产实现可将事务号作为数据库唯一键，并在 `idempotency_record` 中保存请求哈希与响应。

---

## 5. `payment-routing-engine`

```java
public final class PaymentRoutingEngine {
    RouteDecision route(PaymentRequest request);
    Optional<BankId> resolveCardIssuer(String cardNumber);
    Optional<BankId> resolveBic(String bic);
}
```

路由决策顺序：

1. 卡号存在 → 最长 BIN 匹配 → `CARD_UNIONPAY`。
2. 付款行 == 收款行 → `INTRA_BANK`。
3. 跨境：
   - 有可用 BIC；
   - CNY → `CROSS_BORDER_CIPS`；
   - 非 CNY → `CROSS_BORDER_SWIFT`。
4. 国内非 CNY → `CROSS_BORDER_SWIFT`（演示规则）。
5. 国内 CNY：
   - `amount >= threshold` → `INTERBANK_RTGS`；
   - 否则 → `INTERBANK_DNS`。

默认阈值 `1,000,000.00 CNY`，可构造注入。

---

## 6. 行内与支行往来

### 6.1 `IntraBankTransferService`

```java
public TransferReceipt transfer(TransferCommand command);
```

校验：同一法人、币种一致、金额为正、收付款账户不同。
记账：借付款人客户存款，贷收款人客户存款。

### 6.2 `InterBranchAccountingService`

```java
public InterBranchTransferReceipt transfer(InterBranchTransferCommand command);
public BranchPosition position(BranchId branchId);
public List<BranchPosition> positions(BankId bankId);
```

记账（付款支行 → 收款支行）：

```text
借：付款支行 客户存款
贷：付款支行 行内往来-应付
借：收款支行 行内往来-应收
贷：收款支行 客户存款
```

内部往来账户按 `IB-DUE-FROM:<bank>:<branch>` 与 `IB-DUE-TO:<bank>:<branch>` 懒创建。

`BranchPosition.netPosition = dueFrom - dueTo`，正数表示净应收，负数表示净应付。

---

## 7. `clearing-engine`

### 7.1 双边轧差

`BilateralNettingCalculator`：

```text
对每条指令 (D → C, amount)：
  pair = 规范化排序(D, C)
  若 pair.first == D，则 pair 净额 -= amount
  否则 pair 净额 += amount
```

返回 `Map<BankPair, Money>`，以 `pair.first` 为视角：正数应收，负数应付。

### 7.2 多边净额

`MultilateralNettingEngine`：

```text
net[debtor]   -= amount
net[creditor] += amount
```

所有净头寸之和必须为零。

### 7.3 贪心划拨规划

`GreedySettlementPlanner`：

```text
debtors   = 所有净付银行，按金额升序（最大净付优先）
creditors = 所有净收银行，按金额降序（最大净收优先）

while debtors 非空 且 creditors 非空:
    d = debtors.poll()
    c = creditors.poll()
    t = min(abs(d), c)
    生成结算指令 d → c, t
    若 d 仍有余额，放回 debtors
    若 c 仍有余额，放回 creditors
```

复杂度：O(n log n + k log n)，其中 n 为银行数，k 为划拨笔数。
贪心目标是减少划拨笔数，但不保证数学意义上的全局最优；生产可替换为
最小费用流或流动性节约算法（LSM）。

### 7.4 `ClearingResult`

```java
public record ClearingResult(String batchId, int instructionCount, Money grossAmount,
                             Map<BankId, Money> netPositions,
                             List<SettlementInstruction> settlementInstructions,
                             Instant clearedAt) {
    int settlementTransferCount();
    Money totalSettlementAmount();
    int savedTransfers();
}
```

---

## 8. 清算账户与结算

### 8.1 `SettlementAccount`

```text
可用余额 = 余额 - 冻结金额
```

方法：`reserve`、`release`、`debit`、`credit`。扣款前检查可用余额，冻结资金不可用于支付。

### 8.2 `SettlementAccountBook`

- `transfer(from, to, amount)`：RTGS 单笔划拨，先扣付款行，失败则回滚。
- `settleNetPositions(Map<BankId, Money>)`：DNS 批量结算。
  1. 校验净头寸合计为零。
  2. 校验所有净付行可用余额充足。
  3. 统一应用扣款/入账；任何前置校验失败则整批不落账。

### 8.3 `SettlementEngine`

- `settleRtgs(SettlementInstruction)` → `SettlementReceipt`
- `settleDns(ClearingResult)` → `SettlementBatchReceipt`
- `DnsSettlementEngine` 使用净头寸原子落账，而不是逐笔指令划拨。

---

## 9. `liquidity-management`

`LiquidityManagementService` 计算：

```text
available = balance - reserved
surplus   = available - minimumRequired
breached  = surplus < 0
```

`projectPayment(bank, payment)` 只做模拟，不实际扣款，用于支付前流动性预检。

---

## 10. `interbank-transfer`

### 10.1 依赖

```text
Ledger
PaymentRoutingEngine
ClearingEngine
SettlementEngine
SettlementAccountBook
```

### 10.2 RTGS 流程

```text
1. 查询客户账户，校验不同银行、同币种
2. 路由 → INTERBANK_RTGS
3. 校验客户余额与清算账户可用余额
4. 记跨行账务：
   借 付款客户
   贷 付款行 存放央行款项
   借 收款行 存放央行款项
   贷 收款客户
5. 清算账户 transfer(from, to)
6. 若结算失败，反向记账补偿
7. 返回 SETTLED 回执
```

### 10.3 DNS 流程

```text
1. 路由 → INTERBANK_DNS
2. 校验客户余额 - 已冻结金额 >= 本笔金额
3. 加入批次，增加客户冻结金额
4. 返回 PENDING 回执

日终 flushDns(batchId)：
5. 生成 ClearingInstruction
6. 多边轧差 → ClearingResult
7. settlementAccountBook.settleNetPositions(...)
8. 逐笔记跨行账务
9. 失败则反向分录 + 反向净头寸
10. 成功则移除批次、释放冻结
```

### 10.4 冻结资金

`pendingDebits: Map<AccountId, Money>` 记录同一客户在未结算 DNS 批次中的待扣金额，
防止客户在日间重复使用同一笔资金。

### 10.5 补偿

- `reverseJournalQuietly`：生成反向凭证，事务号为原事务号 + `-REV`。
- `reverseSettlementQuietly`：对净头寸取反后再次批量结算。
- 补偿失败会作为 suppressed exception 附加到原始异常，生产应进入差错池。

---

## 11. `cross-border-transfer`

`CrossBorderTransferService.accept(command)`：

1. 构造 `PaymentRequest.crossBorder`。
2. 调用路由引擎。
3. 仅接受 `CROSS_BORDER_CIPS` / `CROSS_BORDER_SWIFT`。
4. 生成报文引用：`CIPS-<txId>-<reference>` 或 `SWIFT-<txId>-<reference>`。

当前不移动资金，只验证跨境路由与报文编号规则。

---

## 12. `simulators`

| 模拟器 | 作用 |
| --- | --- |
| `SimulationContext` | 组装目录、账务、清算、结算、路由、流动性、对账服务 |
| `CentralBankSimulator` | 清算账户开立与 RTGS/DNS 结算 |
| `CommercialBankSimulator` | 客户账户开立与余额查询 |
| `UnionPaySimulator` | BIN 解析与授权 |
| `NuccSimulator` | 多边清分 + DNS 结算 |
| `CipsSimulator` | 跨境人民币报文受理 |
| `DemoApplication` | 打印演示场景 |

`SimulationContext` 的期初处理：

```text
开立央行清算账户与存放央行款项：
借 存放央行款项
贷 期初权益

开立客户存款：
借 期初权益
贷 客户存款
```

---

## 13. 并发与时间

- `InMemoryLedger.post` 使用单一写锁。
- `SettlementAccountBook` 的资金操作使用对象锁。
- `InterbankTransferService` 的编排方法使用 `synchronized`。
- 当前实现未使用分布式锁；生产需要数据库行锁/乐观锁或分布式协调。
- 所有业务对象使用 `Instant`；测试不依赖具体时间。
- 生产应引入业务日期（`valueDate`）与系统时间分离，处理日切、截止时间和时区。

---

## 14. 配置项

业务数据统一放在 `platform-common/src/main/resources/clearing.properties`（UTF-8），
可用 `-Dclearing.config=<文件路径>` 指向外部文件覆盖。加载顺序为外部文件优先、classpath 默认文件兜底；
键缺失或格式非法时抛 `ConfigurationException`，异常信息包含键名与配置来源。

| 配置键 | 当前值 | 说明 |
| --- | --- | --- |
| `bank.codes` / `bank.<code>.*` | 7 家机构 | 全称、简称、CNAPS 类别、BIC |
| `bin.prefixes` / `bin.<prefix>.*` | 6 个 BIN | 发卡行、卡类型、国家 |
| `cnaps.codes` | 8 个联行号 | CNAPS 目录 |
| `branch.codes` / `branch.<id>.*` | 6 家支行 | 所属银行、名称、CNAPS、BIC |
| `simulation.banks` / `simulation.bank.<code>.*` | ICBC/CCB/BOC/ABC | 清算账户所属支行与初始流动性 |
| `simulation.rtgsThreshold` | 1,000,000.00 CNY | `SimulationContext.create()` 默认阈值 |
| `demo.*` | 见配置文件 | 演示账户、金额、交易号、批次与 9 笔清分指令 |
| 默认币种 | CNY | `Money.CNY` |
| 金额精度 | 2 位 | `Money.SCALE` |
| DNS 批次币种 | 单币种 | `MultilateralNettingEngine` 校验 |
| 清算账户冻结 | 无自动规则 | 由 `SettlementAccount.reserve` 触发 |

账务标识前缀（`CB-DUE-FROM:`、`OPENING-EQUITY:`、`SI-RTGS-`、`IB-DUE-TO` 等）属于账务约定，
多个模块必须一致，保留在代码常量中，不做配置化。

---

## 15. 扩展点

1. **目录存储**：将 `BinRegistry`、`BranchDirectory` 替换为数据库/缓存实现。
2. **账务存储**：`Ledger` 接口可替换为 JDBC/JPA 实现。
3. **清算规划**：`GreedySettlementPlanner` 可替换为最小费用流/LSM。
4. **路由规则**：将 `PaymentRoutingEngine` 内部 if/switch 替换为规则引擎。
5. **结算通道**：增加 CIPS、SWIFT、银联、网联专用结算实现。
6. **消息机制**：增加 Outbox/Inbox 与事件总线。
7. **可观测性**：增加 Micrometer 指标、OpenTelemetry 链路、审计日志。

---

## 16. 代码示例

```java
SimulationContext context = SimulationContext.create(Money.cny("5000.00"));

context.openCustomerAccount("ICBC-BJ-ALICE", BankId.of("ICBC"),
        BranchId.of("ICBC-BJ-001"), Money.cny("100000.00"));
context.openCustomerAccount("CCB-BJ-CAROL", BankId.of("CCB"),
        BranchId.of("CCB-BJ-001"), Money.cny("50000.00"));

InterbankPaymentReceipt receipt = context.interbankTransferService().pay(
        InterbankPaymentCommand.of(TransactionId.of("PAY-001"),
                AccountId.of("ICBC-BJ-ALICE"), AccountId.of("CCB-BJ-CAROL"),
                Money.cny("10000.00")));

System.out.println(receipt.status()); // SETTLED
System.out.println(context.settlementAccountBook().balance(BankId.of("ICBC")));
```

更多算法细节见 [清分算法](clearing-algorithms.md)，账务处理见 [账务规则](accounting-rules.md)。
