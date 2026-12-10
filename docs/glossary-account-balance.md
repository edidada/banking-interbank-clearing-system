# 术语：账户余额

## 1. 一句话定义

账户余额是按会计科目**正常余额方向**累计出来的差额：借方科目等于"借方累计 − 贷方累计"，
贷方科目反过来。它回答"这个账户现在有多少钱"，但**不等于可用金额**——可用金额还要扣冻结。

## 2. 两个容易混淆的口径

| 口径 | 计算 | 本项目字段 | 用途 |
| --- | --- | --- | --- |
| 账面余额 | 借贷累计按方向轧差 | `LedgerAccount.balance()`、`SettlementAccount.balance()` | 记账、对账、报表 |
| 可用余额 | 账面余额 − 冻结 | `SettlementAccount.available()` | 能不能付出这笔钱 |

客户存款是**贷方科目**（银行欠客户的钱），余额 = 贷方累计 − 借方累计；
"存放央行款项"是**借方科目**，余额 = 借方累计 − 贷方累计。方向搞反，账就全错。

## 3. 在本项目里的实现

| 位置 | 说明 |
| --- | --- |
| `ledger-engine/.../LedgerAccount.java` | 保存 `debitTotal`、`creditTotal`，`balance()` 按 `AccountType.normalBalance()` 计算 |
| `ledger-engine/.../LedgerAccount#signedDelta` | 把一笔分录折成对余额的带符号影响，供过账前试算 |
| `ledger-engine/.../LedgerAccount#validateBalance` | 非透支科目出现负余额直接拒绝（`InsufficientFundsException`） |
| `settlement-account/.../SettlementAccount.java` | 清算账户：`balance`、`reserved`、`available = balance - reserved` |
| `persistence-sqlite/.../SqliteLedger.java` | 表里只存借贷累计，余额查询时重算；凭证与余额更新在同一事务 |
| `persistence-sqlite/.../SqliteSettlementAccountBook.java` | 表里存 `balance` 与 `reserved` 两列 |

SQLite 中的形态：

```sql
-- 客户账户：余额由累计重算，不存冗余余额
SELECT id, debit_total, credit_total FROM ledger_account WHERE id = 'ICBC-BJ-ALICE';

-- 清算账户：直接存余额与冻结
SELECT bank_id, balance, reserved FROM settlement_account;
```

## 4. 一次演示里的余额变化

以默认配置（`clearing.properties`）为例：

| 步骤 | alice（工行北京） | bob（工行上海） | carol（建行北京） |
| --- | --- | --- | --- |
| 开户 | 100 000.00 | 50 000.00 | 50 000.00 |
| 行内转账 1 000 | 99 000.00 | 51 000.00 | 50 000.00 |
| 支行往来 500 | 98 500.00 | 51 500.00 | 50 000.00 |
| 跨行 RTGS 10 000 | 88 500.00 | 51 500.00 | 60 000.00 |

央行清算账户（只受 RTGS 影响，演示未做 DNS 结算）：
工行 `1 000 000 − 10 000 = 990 000.00`，建行 `2 000 000 + 10 000 = 2 010 000.00`。

日志里能直接核对：

```text
intra-bank transfer settled: ... fromBalance=99000.00 CNY, toBalance=51000.00 CNY
central bank settlement accounts: ICBC=990000.00 CNY, CCB=2010000.00 CNY
```

## 5. 常见坑

| 坑 | 后果 | 本项目怎么防 |
| --- | --- | --- |
| 借贷方向搞反 | 余额符号反、对账永远不平 | 科目类型决定正常方向，`signedDelta` 统一折算 |
| 只看余额不看冻结 | 把已冻结资金又付出去 | `available()` 才做扣款校验 |
| 用 `double` 算钱 | 0.01 累加误差 | `Money` + `BigDecimal`，两位小数，非法精度直接抛异常 |
| 先记账后校验 | 透支账户被写进去 | 先算 projected 余额并 `validateBalance`，再落库 |
| 并发覆盖余额 | 丢失更新 | 本项目单连接 + 单事务串行；生产需乐观锁/行锁 |

## 6. 如何验证

> 以下命令在 Git Bash / WSL 下执行；PowerShell 可直接用 DB 工具打开 `data/clearing.db`。

```bash
# 看余额（只读，不会改库）
python - <<'PY'
import sqlite3
c = sqlite3.connect('data/clearing.db')
print(c.execute("select id, debit_total, credit_total from ledger_account order by id").fetchall())
print(c.execute("select bank_id, balance, reserved from settlement_account order by bank_id").fetchall())
PY

mvn -B -pl ledger-engine -am test -Dtest=InMemoryLedgerTest
mvn -B -pl persistence-sqlite -am test -Dtest=SqliteLedgerTest
```

`SqliteLedgerTest` 会验证：过账后余额正确、重复交易号被拒、透支凭证整笔回滚（凭证数和分录数都不增加）、
重开数据库后余额仍一致。

## 7. 生产环境注意事项

- 日切时要生成余额快照，余额与流水必须能相互重算。
- 除可用余额外，还有透支额度、最低留存、质押/保证金等口径，需按产品定义拆分。
- 计息、罚息基于日终余额，必须币种、起息日、计息基数分开管理。
- 对账以分录为准，余额是派生值；不允许"只改余额不改分录"。

相关文档：[账务规则](accounting-rules.md)、[术语：清算安排](glossary-clearing-arrangement.md)、[数据库设计](database-design.md)。
