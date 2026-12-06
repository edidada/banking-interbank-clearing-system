# 概要设计

## 1. 角色

| 角色 | 关注点 |
| --- | --- |
| 个人/企业客户 | 转账是否成功、到账时间、手续费、失败原因 |
| 商业银行渠道 | 支付受理、限额、路由、客户账务 |
| 商业银行清算部门 | 清算账户头寸、净头寸、日终结算 |
| 中央银行 | 清算账户管理、RTGS/DNS 结算、流动性监督 |
| 清算机构（银联/网联） | 交易转接、清分、差错处理 |
| 跨境支付机构（CIPS/SWIFT） | 报文、代理行、跨境结算 |
| 运维与对账人员 | 对账、差异、补偿、审计 |

---

## 2. 用例

| 编号 | 用例 | 参与者 | 结果 |
| --- | --- | --- | --- |
| UC-01 | 行内转账 | 客户、商业银行 | 客户账户余额变化，全行存款总额不变 |
| UC-02 | 支行间内部转账 | 支行、总行 | 生成行内往来应收/应付，支行头寸更新 |
| UC-03 | 卡交易 BIN 路由 | 收单行、银联 | 根据卡号识别发卡行并选择卡组织通道 |
| UC-04 | 跨行小额支付 | 客户、商业银行、网联/清算所 | 进入 DNS 批次，日终净额结算 |
| UC-05 | 跨行大额支付 | 客户、商业银行、央行 | RTGS 逐笔实时结算 |
| UC-06 | 多边净额清算 | 清算所 | 生成最少划拨笔数的结算指令 |
| UC-07 | 央行清算账户管理 | 央行 | 开户、冻结、可用余额、资金划拨 |
| UC-08 | 流动性监控 | 商业银行 | 可用头寸、最低准备金、缺口预警 |
| UC-09 | 跨境人民币支付 | 客户、CIPS 参与者 | 生成 CIPS 报文引用 |
| UC-10 | 跨境外币支付 | 客户、SWIFT 参与者 | 生成 SWIFT 报文引用 |
| UC-11 | 对账 | 对账人员 | 匹配内部/外部流水，分类差异 |
| UC-12 | 故障补偿 | 运维、系统 | 反向分录/反向净头寸恢复一致性 |

---

## 3. 限界上下文

```mermaid
flowchart TB
    subgraph Directory[机构目录上下文]
        D1[BIN]
        D2[CNAPS]
        D3[BIC]
        D4[Branch]
    end

    subgraph Payment[支付上下文]
        P1[行内支付]
        P2[跨行支付]
        P3[卡支付]
        P4[跨境支付]
    end

    subgraph Clearing[清分上下文]
        C1[双边轧差]
        C2[多边净额]
        C3[划拨规划]
    end

    subgraph Settlement[结算上下文]
        S1[清算账户]
        S2[RTGS]
        S3[DNS]
        S4[流动性]
    end

    subgraph Accounting[账务上下文]
        A1[复式记账]
        A2[支行往来]
        A3[总账]
    end

    subgraph Control[控制上下文]
        R1[对账]
        R2[差错处理]
        R3[审计]
    end

    Directory --> Payment
    Payment --> Clearing
    Clearing --> Settlement
    Payment --> Accounting
    Settlement --> Accounting
    Accounting --> Control
    Settlement --> Control

    style Directory fill:#eef6ff,stroke:#4a90e2
    style Payment fill:#f3fff3,stroke:#4caf50
    style Clearing fill:#fff8e1,stroke:#f9a825
    style Settlement fill:#fce4ec,stroke:#d81b60
    style Accounting fill:#f3e5f5,stroke:#8e24aa
    style Control fill:#eceff1,stroke:#546e7a
```

上下文之间的合作关系：

- 支付上下文**依赖**机构目录做路由，但目录不反向依赖支付。
- 清分上下文只接受支付指令并输出净头寸/结算指令，不直接改账。
- 结算上下文拥有央行清算账户，负责最终资金划拨。
- 账务上下文记录客户和银行内部账务，是会计事实来源。
- 对账上下文读取账务、清算、结算结果，不参与实时交易。

---

## 4. 核心领域概念

| 概念 | 含义 |
| --- | --- |
| `BankId` | 银行法人标识，例如 ICBC |
| `BranchId` | 支行标识 |
| `AccountId` | 账务账户标识 |
| `TransactionId` | 一次原子账务事务的幂等键 |
| `Money` | 金额 + 币种，固定两位小数 |
| `AccountType` | 会计科目类型，决定正常余额方向和是否允许透支 |
| `JournalEntry` | 借贷平衡的复式记账凭证 |
| `ClearingInstruction` | 一条待清分的跨行支付指令 |
| `BankPair` | 规范化排序的银行对，双边轧差键 |
| `SettlementInstruction` | 净额轧差后生成的资金划拨指令 |
| `SettlementAccount` | 银行在央行的清算账户 |
| `LiquidityPosition` | 可用余额、准备金、最低要求、缺口 |
| `ReconciliationItem` | 单笔对账结果与差异类型 |

---

## 5. 路由设计

### 5.1 路由优先级

```text
1. 卡号存在       → CARD_UNIONPAY（BIN 解析发卡行）
2. 同一法人        → INTRA_BANK
3. 跨境 + CNY      → CROSS_BORDER_CIPS
4. 跨境 + 非 CNY   → CROSS_BORDER_SWIFT
5. 国内 + 金额≥阈值 → INTERBANK_RTGS
6. 国内 + 金额<阈值 → INTERBANK_DNS
```

### 5.2 路由输入

| 字段 | 说明 |
| --- | --- |
| 付款行/收款行 | `BankId` |
| 金额/币种 | `Money` |
| 卡号 | 可选，卡交易时用于 BIN 解析 |
| 目标 BIC | 可选，跨境支付时使用 |
| 跨境标志 | 是否跨境 |
| 国家/地区 | 用于跨境路由与合规扩展 |

### 5.3 路由扩展点

- 按币种配置不同 RTGS 阈值。
- 按支付类型（工资、公共缴费、证券结算）选择通道。
- 按参与者状态（在线、停运、限额）降级。
- 按通道成本和时效做多目标优化。
- 按监管要求强制走特定通道。

---

## 6. 关键时序

### 6.1 卡交易 BIN 路由

```mermaid
sequenceDiagram
    participant Acq as 收单行
    participant UP as 银联模拟器
    participant BIN as BinRegistry
    participant Iss as 发卡行
    Acq->>UP: 卡号 + 金额
    UP->>BIN: lookup(cardNumber)
    BIN-->>UP: BinEntry(issuer, cardType)
    UP->>Iss: 授权请求
    Iss-->>UP: 授权结果
    UP-->>Acq: 交易结果
```

### 6.2 跨境支付

```mermaid
sequenceDiagram
    participant Bank as 汇出行
    participant R as 路由引擎
    participant CIPS as CIPS/SWIFT 模拟器
    participant Bene as 汇入行
    Bank->>R: 跨境支付请求
    R->>R: 币种 + BIC 校验
    R-->>Bank: CIPS 或 SWIFT
    Bank->>CIPS: 生成报文引用
    CIPS->>Bene: 报文转发（模拟）
```

### 6.3 流动性预警

```mermaid
sequenceDiagram
    participant L as 流动性服务
    participant A as 清算账户
    L->>A: 查询余额/冻结
    L->>L: 可用余额 - 最低要求
    alt 缺口 < 0
        L-->>L: 触发预警/补足建议
    else 有盈余
        L-->>L: 可支持新增支付
    end
```

---

## 7. 状态机

### 7.1 跨行支付

```mermaid
stateDiagram-v2
    [*] --> ROUTED
    ROUTED --> SETTLED: RTGS 成功
    ROUTED --> PENDING: 进入 DNS 批次
    ROUTED --> REJECTED: 路由/校验失败
    PENDING --> SETTLED: 日终批次结算成功
    PENDING --> PENDING: 流动性不足/批次重试
    PENDING --> FAILED: 人工取消/超时
    SETTLED --> REVERSED: 差错冲正
```

### 7.2 清算批次

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> CLEARING: 截止收单
    CLEARING --> CLEARED: 轧差完成
    CLEARING --> FAILED: 数据校验失败
    CLEARED --> SETTLING: 提交结算
    SETTLING --> SETTLED: 全部成功
    SETTLING --> QUEUED: 流动性不足
    QUEUED --> SETTLING: 补足流动性
    SETTLED --> RECONCILED: 对账完成
```

### 7.3 结算账户

```text
正常 → 冻结（准备金/司法冻结）→ 正常
正常 → 透支（仅限允许日间透支的账户）→ 正常
正常 → 关闭（余额为零且无未结算指令）
```

---

## 8. 业务规则

| 编号 | 规则 |
| --- | --- |
| BR-01 | 行内转账要求付款人与收款人属于同一法人银行 |
| BR-02 | 跨行转账要求付款人与收款人属于不同法人银行 |
| BR-03 | 金额必须为正，固定两位小数，币种必须匹配 |
| BR-04 | 复式记账凭证必须借贷平衡 |
| BR-05 | 非透支账户余额不得为负 |
| BR-06 | 同一 `TransactionId` 不得重复记账 |
| BR-07 | 双边/多边净头寸合计必须为零 |
| BR-08 | DNS 批次必须使用单一币种 |
| BR-09 | 清算账户可用余额 = 余额 - 冻结金额 |
| BR-10 | 净付行流动性不足时 DNS 批次不得部分落账 |
| BR-11 | 卡交易必须能解析 BIN，否则拒绝路由 |
| BR-12 | 跨境支付必须有可用 BIC |
| BR-13 | 对账以业务 reference 为匹配键，金额/币种必须一致 |
| BR-14 | 所有差错必须可追溯、可补偿、可审计 |

---

## 9. 非功能需求

| 类别 | 要求 |
| --- | --- |
| 正确性 | 借贷平衡、净头寸为零、金额无精度损失 |
| 一致性 | 账务与结算最终一致，异常可补偿 |
| 性能 | 单批清分 O(n log n)；内存实现支持万级指令演示 |
| 可用性 | 单模块故障不影响目录查询与已落账数据 |
| 可维护性 | 模块边界清晰、无循环依赖、单元测试覆盖核心规则 |
| 可测试性 | 服务可注入依赖，目录/账户/时钟可替换 |
| 可审计性 | 凭证、分录、回执、对账结果可查询 |
| 安全性 | 生产需接入身份认证、签名、加密、权限与审计 |
| 合规性 | 生产需满足监管报送、反洗钱、限额、制裁名单等要求 |

---

## 10. 设计权衡

| 决策 | 选择 | 理由 | 代价 |
| --- | --- | --- | --- |
| 金额类型 | `BigDecimal` | 避免浮点误差 | 性能低于 long 分值 |
| 账务模型 | 复式记账 | 可审计、可校验 | 实现复杂度高 |
| 清算 | 多边净额 + 贪心 | 减少划拨笔数 | 贪心不保证理论最优 |
| 结算 | RTGS + DNS | 覆盖大额实时与小额批量 | 两套流程 |
| 一致性 | 本地事务 + 补偿 | 演示可实现 | 生产需消息与持久化 |
| 部署 | 模块化单体 | 易运行、易测试 | 扩展性有限 |
| 存储 | 内存 | 无外部依赖 | 重启丢失，需持久化演进 |

---

## 11. 待扩展问题

- 多币种清算与跨币种结算。
- 日间透支、抵押品与流动性节约算法（LSM）。
- 清算窗口、截止时间、排队释放规则。
- 冲正、退汇、查询查复、差错池。
- 批量代付、代收、净额借记。
- 参与者限额、黑名单、制裁名单。
- 监管报送与审计留痕。
- 多活部署与灾备切换。
