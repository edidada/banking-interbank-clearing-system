# 术语：清算安排

## 1. 一句话定义

清算安排（clearing & settlement arrangement）是一整套制度加技术的约定：
**哪些机构参与、什么时点、按什么规则轧差、用哪个账户、生成什么划拨指令、出问题怎么办。**
它决定了"一笔跨行支付从记账到最终到账"的路径。

## 2. 先分清"清算"和"结算"

| 环节 | 英文 | 做什么 | 本项目 |
| --- | --- | --- | --- |
| 清算 | clearing | 算账：把一堆支付指令按机构轧差，算出谁净收谁净付 | `ClearingEngine`（双边/多边、最少划拨） |
| 结算 | settlement | 划钱：按清算结果动央行清算账户，完成最终资金转移 | `SettlementEngine`（RTGS 逐笔 / DNS 批量） |

清算不改钱，只改"谁欠谁"；结算才真正动钱。两者混为一谈，就会出现"账平了但钱没到"的误解。

## 3. 一个完整清算安排包含的要素

| 要素 | 要回答的问题 | 本项目对应 |
| --- | --- | --- |
| 参与机构 | 谁有资格参加 | `bank.codes`、`simulation.banks` |
| 清算账户 | 钱放在哪个账户划 | `settlement_account` 表、`SettlementAccountBook` |
| 清算方式 | 逐笔实时还是批量净额 | `PaymentRoutingEngine`：≥ 阈值走 RTGS，否则 DNS |
| 轧差口径 | 双边还是多边、按什么维度 | `calculateBilateral` / `clearMultilateral` |
| 划拨指令 | 轧差后生成几笔、怎么生成 | `GreedySettlementPlanner`（最大堆/最小堆贪心） |
| 时点 | 什么时候清算、什么时候结算 | 本项目同步执行；生产有清算窗口与日切 |
| 流动性 | 净付行钱不够怎么办 | `LiquidityManagementService`、`SettlementAccount.available` |
| 异常与对账 | 失败、差异怎么处理 | 补偿分录、`ReconciliationService` |
| 留痕 | 事后怎么查 | SQLite：批次、指令、净头寸、划拨指令、结算流水 |

## 4. 本项目的一次完整链路

```text
支付指令
  │ 1. 路由：卡 BIN → 行内 → 跨境 → RTGS/DNS（金额阈值）
  ▼
账务记账（Ledger：客户账户、存放央行款项）
  │ 2. 跨行 RTGS：立即结算；DNS：先挂起并预留客户资金（pendingDebits）
  ▼
清分（ClearingEngine）
  │ 3. 双边余额 / 多边净头寸；贪心算法生成最少划拨笔数
  ▼
结算（SettlementEngine）
  │ 4. RTGS 逐笔划拨；DNS 日终按净头寸一次性原子划拨
  ▼
对账（ReconciliationService）
  │ 5. 内部指令 vs 外部对账文件，标记金额不符/缺失
  ▼
落库（persistence-sqlite）
```

关键代码：

| 步骤 | 类 |
| --- | --- |
| 路由 | `payment-routing-engine/.../PaymentRoutingEngine.java` |
| 记账 | `intra-bank-transfer`、`inter-branch-accounting`、`interbank-transfer` + `ledger-engine` |
| 清分 | `clearing-engine/.../ClearingEngine.java`、`MultilateralNettingEngine.java`、`GreedySettlementPlanner.java` |
| 结算 | `settlement-engine/.../SettlementEngine.java` + `settlement-account` |
| 流动性 | `liquidity-management/.../LiquidityManagementService.java` |
| 对账 | `reconciliation-engine/.../ReconciliationService.java` |
| 持久化 | `persistence-sqlite/.../ClearingRepository.java`、`SqliteSettlementAccountBook.java` |

## 5. 演示里的 9 → 2

`demo.instruction.P1..P9` 共 9 笔、全额 140.00：

| 银行 | 净头寸 |
| --- | --- |
| ICBC | −80.00（净付） |
| CCB | +55.00（净收） |
| BOC | +25.00（净收） |

净头寸合计为 0，最终只需 2 笔划拨：`ICBC → CCB 55.00`、`ICBC → BOC 25.00`，
合计 80.00 = ICBC 的净付额，节省 7 笔。

注意演示只做到"清分 + 落库"，**没有调用 `settleDns`**，所以央行清算账户仍只反映 RTGS 的 ±10 000；
日志里 `settlement instruction generated` 是"生成指令"，不是"已划拨"。

## 6. RTGS 与 DNS 的差别

| 维度 | RTGS | DNS |
| --- | --- | --- |
| 时点 | 逐笔实时 | 日间收集，日终批量 |
| 金额 | 大额（本项目默认阈值 1 000 000） | 小额（低于阈值） |
| 轧差 | 不轧差，逐笔全额 | 多边净额 |
| 流动性占用 | 每笔立即占用 | 先预留客户资金，日终一次性占用 |
| 终局性 | 实时终局 | 批量结算后终局 |
| 本项目入口 | `settleRtgs` | `flushDns` → `settleDns` |

## 7. 时点、终局性与流动性

- **终局性（finality）**：结算完成即不可撤销。RTGS 是逐笔终局；DNS 是整批原子终局，
  本项目 `settleNetPositions` 先校验所有净付行流动性，再统一记账，任一家不足则整批不生效。
- **流动性安排**：净付行在央行账户必须有足够可用余额，否则批量结算失败；
  演示用初始流动性 `simulation.bank.<code>.liquidity` 控制。
- **时点**：本项目没有日切、清算窗口、排队机制，一次调用即完成；生产必须显式建模。

## 8. 配置与数据落在哪

```properties
simulation.rtgsThreshold=1000000.00   # 默认 RTGS 阈值
demo.rtgsThreshold=5000.00            # 演示用低阈值，让 1 万元走 RTGS
db.path=data/clearing.db              # 清算结果落库位置
```

| 表 | 记录什么 |
| --- | --- |
| `clearing_batch` | 批次号、全额、指令笔数、划拨笔数、清算时间 |
| `clearing_instruction` | 参与清分的原始指令 |
| `clearing_net_position` | 每家银行的净头寸（正收负付） |
| `clearing_settlement_instruction` | 轧差后生成的划拨指令 |
| `settlement_transfer` | RTGS 实际划拨流水 |
| `settlement_position` | DNS 净额结算的账户变动 |

## 9. 如何验证

> 以下命令在 Git Bash / WSL 下执行；PowerShell 可直接用 DB 工具打开 `data/clearing.db`。

```bash
# 看清分结果
python - <<'PY'
import sqlite3
c = sqlite3.connect('data/clearing.db')
print(c.execute("select batch_id, gross_amount, instruction_count, settlement_transfer_count from clearing_batch").fetchall())
print(c.execute("select bank_id, amount from clearing_net_position order by bank_id").fetchall())
print(c.execute("select debtor_bank, creditor_bank, amount from clearing_settlement_instruction").fetchall())
PY

mvn -B -pl clearing-engine -am test
mvn -B -pl settlement-engine -am test
```

## 10. 与生产清算安排的差距

生产还要处理：清算窗口与截止时间、排队与优先级、日间透支与质押、流动性节约机制（LSM）、
参与者状态（正常/停业/退出）、切日与余额结转、CNAPS/网联/银联各自报文规范、差错与退汇、
监管报送与审计。本项目只保留主干：**路由 → 账务 → 清分 → 结算 → 对账 → 留痕**。

相关文档：[清分算法](clearing-algorithms.md)、[业务背景](business-background.md)、
[术语：账户余额](glossary-account-balance.md)、[数据库设计](database-design.md)。
