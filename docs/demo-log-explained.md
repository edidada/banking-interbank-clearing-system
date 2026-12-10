# 演示日志逐行解读

这是 `DemoApplication` 以默认配置跑完一次完整演示后输出的日志。一句话概括：
**行内转账、支行往来、跨行 RTGS 各跑一笔，9 笔跨行支付做多边轧差压成 2 笔划拨，账务与清分结果全部写入 SQLite，全程无异常，耗时 616 ms。**

运行方式（任选其一）：

```bash
mvn -B -q -DskipTests install
mvn -B -q -pl simulators exec:java
```

或在 IDE 中直接 Run `DemoApplication#main`。日志同时写控制台与 `logs/clearing-demo.log`，
配置见 `platform-common/src/main/resources/clearing.properties`、`simulators/src/main/resources/log4j2.xml`。

> 线程名差异：IDE 启动时是 `[main]`；`mvn exec:java` 由 Maven 线程执行，会显示成
> `[com.banking.clearing.simulator.DemoApplication.main()]`，日志内容完全相同。

---

## 1. 原始日志

```text
2026-12-10 14:14:10.206 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - clearing demo started, config=classpath:clearing.properties
2026-12-10 14:14:10.572 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - sqlite database ready: path=D:\develops\git\github\java\banking-interbank-clearing-system\data\clearing.db, recreate=true
2026-12-10 14:14:10.753 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - intra-bank transfer settled: transactionId=DEMO-INTRA-1, from=ICBC-BJ-ALICE, to=ICBC-SH-BOB, amount=1000.00 CNY, fromBalance=99000.00 CNY, toBalance=51000.00 CNY
2026-12-10 14:14:10.775 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - inter-branch transfer settled: transactionId=DEMO-IB-1, branch=ICBC-BJ-001, dueFrom=0.00 CNY, dueTo=500.00 CNY, netPosition=-500.00 CNY
2026-12-10 14:14:10.795 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - interbank payment settled: transactionId=DEMO-RTGS-1, channel=INTERBANK_RTGS, status=SETTLED, amount=10000.00 CNY, sourceBank=ICBC, targetBank=CCB, settlementId=SI-RTGS-DEMO-RTGS-1
2026-12-10 14:14:10.795 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - central bank settlement accounts: ICBC=990000.00 CNY, CCB=2010000.00 CNY
2026-12-10 14:14:10.795 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - multilateral clearing completed: batchId=DEMO-NET-1, grossAmount=140.00 CNY, instructions=9, settlementTransfers=2, savedTransfers=7
2026-12-10 14:14:10.795 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - settlement instruction generated: batchId=DEMO-NET-1, debtorBank=ICBC, creditorBank=CCB, amount=55.00 CNY
2026-12-10 14:14:10.795 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - settlement instruction generated: batchId=DEMO-NET-1, debtorBank=ICBC, creditorBank=BOC, amount=25.00 CNY
2026-12-10 14:14:10.813 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - clearing batch persisted: batchId=DEMO-NET-1, instructions=9, netPositions=3, settlementInstructions=2
2026-12-10 14:14:10.813 INFO  [com.banking.clearing.simulator.DemoApplication.main()] DemoApplication [demo-1a25e967c15] - clearing demo finished, elapsedMs=616
```

---

## 2. 字段格式

格式串：`%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%t] %c{1} [%X{traceId}] - %msg%n`

| 片段 | 示例 | 含义 |
| --- | --- | --- |
| `%d` | `2026-12-10 14:04:28.457` | 毫秒级时间戳 |
| `%-5level` | `INFO ` | 日志级别，左对齐补空格 |
| `%t` | `[com.banking.clearing.simulator.DemoApplication.main()]`（IDE 下为 `[main]`） | 线程名 |
| `%c{1}` | `DemoApplication` | 输出日志的类简名 |
| `%X{traceId}` | `[demo-1a25e8d9b9b]` | MDC 中的链路标识，本次运行唯一，便于串联同一次执行 |
| `%msg` | `... - clearing demo started` | 业务消息，统一 `key=value` 结构 |

`demo-1a25e8d9b9b` 由 `"demo-" + Long.toHexString(System.currentTimeMillis())` 生成，
**每次运行都不同**；同一进程内的所有行共用它，跨线程（如 HTTP 入口）也会按批次重置。

---

## 3. 逐行解读

### 3.0 `sqlite database ready: path=..., recreate=...`

```
path=D:\...\data\clearing.db, recreate=true
```

- 打开 SQLite 数据库（不存在则创建），执行 `db/schema.sql` 建表。
- `recreate=true` 表示本次运行先删除业务表再重建，用于重新跑一轮演示；默认 `false` 会保留历史，
  同一账户号/交易号再次写入会被幂等规则拒绝。
- 路径来自配置 `db.path`，可用 `-Ddb.path=...` 覆盖；日志里打印绝对路径，便于确认写到了哪个文件。

### 3.1 `clearing demo started, config=classpath:clearing.properties`

- 演示启动，打印实际使用的配置来源。
- `classpath:` 表示没有用 `-Dclearing.config` 指定外部文件，用的是
  `platform-common` 里打包的默认配置。
- 若这里显示的是绝对路径，说明本次运行用了外部配置覆盖，数据以该文件为准。

### 3.2 `intra-bank transfer settled ...`

```
transactionId=DEMO-INTRA-1, from=ICBC-BJ-ALICE, to=ICBC-SH-BOB,
amount=1000.00 CNY, fromBalance=99000.00 CNY, toBalance=51000.00 CNY
```

- 工行行内转账：北京 alice 转上海 bob 1000 元。
- 初始余额来自配置 `demo.account.alice.openingBalance=100000.00`、`bob=50000.00`。
- 结果：`100000 - 1000 = 99000`，`50000 + 1000 = 51000`。
- 行内转账只改变客户存款负债结构，不产生跨行清算与央行账户变动。

### 3.3 `inter-branch transfer settled ...`

```
transactionId=DEMO-IB-1, branch=ICBC-BJ-001,
dueFrom=0.00 CNY, dueTo=500.00 CNY, netPosition=-500.00 CNY
```

- alice 再向 bob 转 500 元，两人分属工行北京、上海支行，走**支行内部往来**核算。
- 北京支行记 `行内往来-应付 500`（`dueTo=500`），本身没有应收（`dueFrom=0`）。
- `netPosition = dueFrom - dueTo = -500`，负数表示该支行净应付。
- 全行合并后应收与应付互相抵销，客户存款总额不变。

### 3.4 `interbank payment settled ...`

```
transactionId=DEMO-RTGS-1, channel=INTERBANK_RTGS, status=SETTLED,
amount=10000.00 CNY, sourceBank=ICBC, targetBank=CCB, settlementId=SI-RTGS-DEMO-RTGS-1
```

- 跨行支付：alice（工行）付 carol（建行）10000 元。
- 演示把 RTGS 阈值配成 `demo.rtgsThreshold=5000.00`，10000 ≥ 5000，所以走
  **RTGS 实时全额结算**，`status=SETTLED` 表示已实时落账（不是 PENDING 的 DNS 批量）。
- `settlementId` 是央行侧结算指令号，格式 `SI-RTGS-<交易号>`。

### 3.5 `central bank settlement accounts ...`

```
ICBC=990000.00 CNY, CCB=2010000.00 CNY
```

- 央行清算账户余额（初始值来自 `simulation.bank.<code>.liquidity`）：
  - 工行 `1,000,000.00 - 10,000.00 = 990,000.00`
  - 建行 `2,000,000.00 + 10,000.00 = 2,010,000.00`
- 只有 RTGS 会立刻动这两个账户；后面的 9 笔轧差在演示里只做清分、未执行 DNS 结算，
  所以这里看不到它们的影响。

### 3.6 `multilateral clearing completed ...`

```
batchId=DEMO-NET-1, grossAmount=140.00 CNY, instructions=9,
settlementTransfers=2, savedTransfers=7
```

- 9 笔跨行指令（`demo.instruction.P1..P9`）做多边净额轧差：
  - `grossAmount`：全额合计 `30+20+25+10+5+15+10+20+5 = 140.00`
  - `instructions=9`：参与轧差的笔数
  - `settlementTransfers=2`：轧差后真正需要划拨的笔数
  - `savedTransfers=7`：`9 - 2`，相比逐笔全额节省的笔数
- 各家净头寸：ICBC `-80`、CCB `+55`、BOC `+25`，三者相加为 0，净额守恒。

### 3.7 两行 `settlement instruction generated ...`

```
debtorBank=ICBC, creditorBank=CCB, amount=55.00 CNY
debtorBank=ICBC, creditorBank=BOC, amount=25.00 CNY
```

- 轧差后生成的最终划拨指令：工行分别付建行 55、付中行 25。
- 合计 `55 + 25 = 80`，正好等于净付方 ICBC 的应付额 80。
- 这里只是"生成指令"，演示脚本没有调用 `settleDns`，因此不会改动清算账户余额。
- 生成后 `ClearingRepository` 把批次、9 条指令、3 个净头寸和 2 条划拨指令在**同一事务**内写入 SQLite，
  并输出 `clearing batch persisted: batchId=...` 一行。

### 3.8 `clearing demo finished, elapsedMs=112`

- 全流程正常结束，耗时 112 ms（含配置加载、开户、4 类业务与日志落盘）。
- **出现这一行就说明没有异常**；异常时会改为 `clearing demo failed, elapsedMs=...` 并带堆栈，
  同时进程以非 0 退出码结束。

---

## 4. 三条可独立核对的账

| 核对项 | 方法 | 期望 |
| --- | --- | --- |
| 客户余额 | 初始余额 ± 交易金额 | alice `99000 - 500 = 98500`；bob `51000 + 500 = 51500`（3.3 未直接打印，可自行加日志验证） |
| 净额守恒 | 各行净头寸求和 | `-80 + 55 + 25 = 0` |
| 划拨守恒 | 结算指令合计 = 净付方应付 | `55 + 25 = 80` |
| 央行账户 | 只看 RTGS | 工行 −10000、建行 +10000 |

---

## 5. 异常日志长什么样

| 现象 | 含义 | 处理 |
| --- | --- | --- |
| `clearing demo failed, elapsedMs=...` + 堆栈 | 业务或配置异常中断 | 看堆栈首行异常类型；`ConfigurationException` 多半是配置键缺失/格式错 |
| `missing config key 'xxx' in <来源>` | 配置缺键 | 补 `clearing.properties`，或检查 `-Dclearing.config` 指向的文件 |
| 只有 `started` 没有 `finished` | 进程被杀或卡住 | 检查是否 OOM、是否被 IDE 停止 |
| 完全没有输出 | Log4j2 未初始化 | 确认 `simulators/target/classes/log4j2.xml` 存在、`log4j-core` 在 classpath |
| `WARN` 级别日志 | 目前代码不产生，出现即异常 | 结合上下文排查 |

---

## 6. 相关文件

| 文件 | 作用 |
| --- | --- |
| `simulators/src/main/java/com/banking/clearing/simulator/DemoApplication.java` | 产生这些日志的演示入口 |
| `platform-common/src/main/resources/clearing.properties` | 账户、机构、金额、批次与 9 笔指令 |
| `simulators/src/main/resources/log4j2.xml` | 日志格式、控制台与滚动文件策略 |
| `logs/clearing-demo.log` | 运行后落盘的同一份日志 |
| `data/clearing.db` | SQLite 数据库：账户、凭证、清算账户、清分批次与结算流水 |
| `persistence-sqlite/src/main/java/com/banking/clearing/persistence` | `SqliteLedger`、`SqliteSettlementAccountBook`、`ClearingRepository` |
| [数据库设计](database-design.md) | SQLite 实际表结构（第 0 节）与生产化模型 |
| [启动与清分验证](run-and-verify-clearing.md) | 启动方式、HTTP 触发与日志检索命令 |
| [清分算法](clearing-algorithms.md) | 多边轧差与最少划拨的算法细节 |

