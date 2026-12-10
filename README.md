# Banking Interbank Clearing System

[![CI](https://github.com/edidada/banking-interbank-clearing-system/actions/workflows/ci.yml/badge.svg)](https://github.com/edidada/banking-interbank-clearing-system/actions/workflows/ci.yml)

银行内部及跨行支付清算模拟工程。项目以 Java 17 + Maven 多模块实现，覆盖：

- **Intra-bank Transfer**：行内账户转账。
- **Inter-branch Accounting**：支行、分行内部往来核算。
- **Interbank Clearing**：跨行交易清分、双边余额与多边净额轧差。
- **Interbank Settlement**：银行间 RTGS / DNS 最终资金结算。

同时实现了 BIN 路由、CNAPS 联行号、SWIFT BIC、央行清算账户、流动性监控、
对账、跨境 CIPS/SWIFT 受理，以及央行、商业银行、银联、网联、CIPS 模拟器。

> 本项目用于学习、教学与工程原型验证，**不连接真实支付网络，不可直接用于生产**。
> 示例 BIN、联行号、清算账户余额与机构编码均为演示数据。

---

## 1. 快速开始

环境要求：

- JDK 17+
- Maven 3.9+
- Git

```bash
git clone https://github.com/edidada/banking-interbank-clearing-system.git
cd banking-interbank-clearing-system

# 编译并运行全部单元测试与集成测试
mvn -B verify

# 只运行测试
mvn -B test

# 运行演示场景（清分、行内、跨行 RTGS）
# 仓库里的 data/clearing.db 已含一次演示数据，用 -Ddb.recreate=true 清库重来
mvn -B -q -pl simulators -am install -DskipTests
mvn -B -q -pl simulators exec:java -Ddb.recreate=true
```

演示程序会输出行内转账、支行往来头寸、跨行 RTGS 结算、9 笔支付轧差为 2 笔划拨等结果；
日志同时写入控制台和 `logs/clearing-demo.log`（按日期、序号滚动），核对方法见
[启动与清分验证](docs/run-and-verify-clearing.md)。
机构、支行、账户、金额与清分指令来自
[`clearing.properties`](platform-common/src/main/resources/clearing.properties)，
可用 `-Dclearing.config=<文件路径>` 覆盖。
演示产生的账务、清算账户与清分结果默认写入 SQLite 文件 `data/clearing.db`（随仓库跟踪，
仓库里这份是完成一次演示后的数据快照）；需要重新跑一轮时加 `-Ddb.recreate=true`，
否则会因账户号/交易号已存在而按幂等规则拒绝。

---

## 2. 工程结构

```text
banking-interbank-clearing-system/
├── platform-common/            # Money、ID、会计科目、业务异常
├── bank-directory/             # 银行、BIN、CNAPS、SWIFT BIC、支行目录
├── ledger-engine/              # 复式记账、凭证、余额校验、幂等
├── payment-routing-engine/     # 行内/跨行/卡/跨境路由
├── intra-bank-transfer/        # 行内转账
├── inter-branch-accounting/    # 支行内部往来核算
├── clearing-engine/            # 双边轧差、多边净额、最少划拨规划
├── settlement-account/         # 央行清算账户与准备金
├── settlement-engine/          # RTGS 与 DNS 结算
├── liquidity-management/       # 流动性头寸与缺口
├── reconciliation-engine/      # 对账与差异分类
├── interbank-transfer/         # 跨行支付编排、补偿与批次结算
├── cross-border-transfer/       # CIPS / SWIFT 跨境受理
├── persistence-sqlite/          # SQLite：账务、清算账户、清分结果持久化
├── simulators/                 # 央行、商业银行、银联、网联、CIPS 模拟器
├── integration-tests/          # 跨模块端到端测试
├── docs/                       # 架构、设计、账务、算法与一致性文档
├── benchmark/                  # 性能基准说明（预留）
└── chaos-tests/                # 混沌测试说明（预留）
```

模块依赖方向：

```text
platform-common
   ├── bank-directory
   ├── ledger-engine
   │     ├── intra-bank-transfer
   │     └── inter-branch-accounting
   ├── clearing-engine
   ├── settlement-account
   └── reconciliation-engine

bank-directory + platform-common
   └── payment-routing-engine
         ├── interbank-transfer
         └── cross-border-transfer

clearing-engine + settlement-account + platform-common
   └── settlement-engine
         └── interbank-transfer
```

---

## 3. 核心流程

### 3.1 行内转账

同一法人银行内部转账只改变客户存款负债结构，不改变全行客户存款总额：

```text
借：客户存款（付款人）
贷：客户存款（收款人）
```

### 3.2 支行内部往来

不同支行独立核算时，通过行内往来科目记录内部资金关系：

```text
北京支行：借 客户存款，贷 行内往来-应付
上海支行：借 行内往来-应收，贷 客户存款
```

全行合并后，行内往来应收与应付相互抵销。

### 3.3 跨行 RTGS

跨行实时全额结算同时改变客户账户、商业银行存放央行款项和央行清算账户：

```text
工商银行：借 客户存款，贷 存放央行款项
建设银行：借 存放央行款项，贷 客户存款
人民银行：工行清算账户减少，建行清算账户增加
```

### 3.4 跨行 DNS 清分与净额结算

日间收集跨行支付指令，日终执行：

1. 按银行对计算双边余额。
2. 计算每家银行的多边净头寸（正数为净收，负数为净付）。
3. 使用最大堆/最小堆贪心算法生成最少划拨笔数的结算指令。
4. 一次性、原子地更新所有参与行在央行的清算账户。
5. 生成结算回执并进入对账。

示例：9 笔支付、合计 140 元，轧差后只产生 2 笔划拨（80 元），
详见 [清分算法](docs/clearing-algorithms.md)。

### 3.5 路由优先级

```text
卡 BIN → 行内 → 跨境（CIPS / SWIFT）→ 国内大额 RTGS / 小额 DNS
```

默认 RTGS 阈值为 100 万元，可通过构造函数配置。

---

## 4. 关键设计

| 主题 | 设计 |
| --- | --- |
| 金额 | `Money` + `BigDecimal`，固定两位小数，拒绝精度丢失 |
| 记账 | 复式记账，凭证必须借贷平衡，按币种校验 |
| 幂等 | `TransactionId` 唯一，重复凭证直接拒绝 |
| 余额 | 按会计科目正常余额方向计算，非透支账户禁止负余额 |
| 支行往来 | 应收/应付双科目，支持支行净头寸 |
| 清分 | 双边轧差 + 多边净额 + 贪心最少划拨 |
| 结算 | RTGS 逐笔实时；DNS 净额批量、原子落账 |
| 流动性 | 可用余额 = 余额 - 冻结准备金 |
| 一致性 | 本地事务 + 补偿分录 + 双向对账，详见一致性文档 |
| 日志 | Log4j2，控制台 + 按日期/序号滚动的文件，MDC traceId 关联业务批次 |
| 配置 | 业务数据外置到 `clearing.properties`，启动即校验，`-Dclearing.config` 可覆盖 |
| 存储 | 演示用 SQLite（`persistence-sqlite`，单事务落账），测试用内存实现 |
| 测试 | JUnit 5，单元测试与跨模块集成测试 |

---

## 5. 文档

| 文档 | 内容 |
| --- | --- |
| [业务背景](docs/business-background.md) | 卡 BIN、行内/跨行清算、CNAPS、SWIFT BIC、银行软件系统 |
| [总体架构](docs/architecture.md) | 分层、模块、运行时视图、质量属性 |
| [概要设计](docs/high-level-design.md) | 角色、用例、限界上下文、关键时序 |
| [详细设计](docs/detailed-design.md) | 类设计、接口、不变量、算法与错误处理 |
| [数据库设计](docs/database-design.md) | 表结构、索引、约束、幂等与审计 |
| [账务规则](docs/accounting-rules.md) | 会计科目、借贷方向、各类业务分录示例 |
| [清分算法](docs/clearing-algorithms.md) | 双边/多边轧差、贪心划拨、复杂度与边界 |
| [一致性设计](docs/consistency-design.md) | 幂等、Saga、补偿、Outbox、对账与故障矩阵 |
| [测试说明](docs/testing.md) | 测试分层、覆盖范围、运行方式与扩展建议 |
| [启动与清分验证](docs/run-and-verify-clearing.md) | 可启动入口、Log4j2 日志滚动、HTTP 触发与清分日志核对 |
| [演示日志解读](docs/demo-log-explained.md) | 一次完整演示日志的逐行含义、字段格式与账务核对 |
| [术语：BIN](docs/glossary-bin.md) | 发卡行识别码、最长前缀匹配与卡交易路由 |
| [术语：联行号](docs/glossary-cnaps.md) | CNAPS 12 位行号结构与网点定位 |
| [术语：机构代码](docs/glossary-bank-code.md) | 内部 ID、行别代码、SWIFT BIC 的边界 |
| [术语：账户余额](docs/glossary-account-balance.md) | 借贷方向、账面余额与可用余额 |
| [术语：清算安排](docs/glossary-clearing-arrangement.md) | 清算与结算、RTGS/DNS、轧差与流动性 |
| [功能清单与生产环境差异](docs/feature-list-and-production-gap.md) | 仓库功能边界，与工行生产环境逐维度对比与演进建议 |

---

## 6. GitHub Actions

工作流文件：[`.github/workflows/ci.yml`](.github/workflows/ci.yml)

- 触发：`push` / `pull_request` 到 `main`，以及手动 `workflow_dispatch`。
- 环境：Ubuntu + Temurin JDK 17 + Maven 缓存。
- 命令：`mvn -B -ntp verify`。
- 产物：全部模块的 Surefire 测试报告。

本地复现 CI：

```bash
mvn -B -ntp verify
```

---

## 7. 免责声明

本项目中的银行机构、BIN、CNAPS 行号、SWIFT BIC、账户余额、清算规则与会计处理均为
教学演示用途，不代表任何真实机构或真实支付系统。真实银行核心系统还需满足监管合规、
信息安全、灾备、审计、反洗钱、限额、切日、冲正、差错处理等大量工程与合规要求。

