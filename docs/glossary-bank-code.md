# 术语：机构代码

## 1. 一句话定义

机构代码是"用哪个代码代表哪家银行"的一套标识体系。支付清算里从来不止一套：系统内部 ID、
人行支付系统的行别代码、SWIFT BIC 各管一段，混用就会路由错、账记错、报文发错。

## 2. 本项目里的三层机构标识

| 标识 | 字段 | 示例 | 唯一性 | 用在哪 |
| --- | --- | --- | --- | --- |
| 内部机构标识 | `BankId` | `ICBC` | 本系统内唯一 | 账户、凭证、路由、对账、SQLite 表 |
| 银行类别码（行别代码） | `Bank.cnapsCategory` | `102` | 按银行种类，不唯一 | 联行号前 3 位、分类统计、校验 |
| SWIFT BIC | `Bank.bic` | `ICBKCNBJ` | 全球唯一（8/11 位） | 跨境 CIPS / SWIFT 报文 |

配置里它们出现在同一条机构记录上：

```properties
bank.ICBC.name=中国工商银行
bank.ICBC.shortName=工商银行
bank.ICBC.cnapsCategory=102
bank.ICBC.bic=ICBKCNBJ
```

`Bank` 的构造器会校验：类别码必须是 3 位数字，BIC 必须符合 SWIFT 格式（8 位或 11 位）。
非法配置在启动时就失败，不会带着错代码跑账。

## 3. 为什么要分成三层

- **内部 ID 解决"账挂在哪"**：账务系统只认 `BankId`，它稳定、可读、与外部编码解耦。
  外部代码变更（银行合并、改名）时，只改映射，不动历史凭证。
- **行别代码解决"属于哪类机构"**：`102` 是工行、`103` 农行、`104` 中行、`105` 建行、`301` 交行、`308` 招行、`001` 人行。
  它只表达类别，不能定位到具体机构——多家机构可能共享同一类别码（城商行、农信社尤其明显）。
- **BIC 解决"跨境报文发给谁"**：`ICBKCNBJ` 只用于跨境；国内 RTGS/DNS 报文用联行号，不用 BIC。

## 4. 在本项目的路由与账务里怎么用

| 场景 | 使用的代码 | 代码位置 |
| --- | --- | --- |
| 行内/跨行判定 | `BankId` 相等性 | `PaymentRoutingEngine.route` |
| 跨行目标行校验 | `BankDirectory.require(BankId)` | 同上，找不到即拒绝 |
| 跨境可用性 | `Bank.bic` 是否存在且合法 | 同上，`CROSS_BORDER_*` 分支 |
| 清算账户 | `BankId` 作为 `settlement_account` 主键 | `SqliteSettlementAccountBook` |
| 按类别查机构 | `cnapsCategory` | `BankDirectory.byCnapsCategory("102")` |
| 配置装配 | `bank.codes` + `bank.<code>.*` | `BankDirectory.from` |

## 5. 如何验证

```bash
mvn -B -pl bank-directory -am test -Dtest=BankDirectoryTest
```

- `assemblesAllDirectoriesFromProvidedConfig` 用一份自定义配置装配出 `TBANK`（类别 999、BIC `TESTCNBJ`），
  证明机构、BIN、行号、支行四类目录都由配置驱动。
- 改错类别码（比如两位数字）会直接抛 `IllegalArgumentException`，属于启动期失败。

## 6. 与联行号、BIN 的边界

| 问题 | 用哪个 |
| --- | --- |
| 这笔跨行报文发给哪个网点？ | 联行号 |
| 这笔卡交易是哪家银行发的卡？ | BIN |
| 这个账户属于哪家法人？ | `BankId` |
| 跨境报文接收行是谁？ | SWIFT BIC |
| 这家银行属于哪一类？ | 行别代码（`cnapsCategory`） |

## 7. 生产环境注意事项

- 机构代码要与央行支付系统参与者代码、大额/小额行号、SWIFT 注册信息保持一致，并做**代码映射表**。
- 银行合并、改制、更名会导致代码失效，历史数据必须保留旧代码与生效区间。
- 内部 ID 不要直接使用外部代码，否则外部变更会污染账务主键。
- 本项目为演示，机构集合来自 `clearing.properties`；生产应落到主数据表并做审批与版本管理。

相关文档：[术语：联行号](glossary-cnaps.md)、[术语：BIN](glossary-bin.md)、[账务规则](accounting-rules.md)。