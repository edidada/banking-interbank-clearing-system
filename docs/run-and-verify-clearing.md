# 启动入口、HTTP 请求与清分日志验证指南

本文回答三个问题：

1. 仓库里哪些 `main` 函数/入口可以直接启动？
2. 怎样"发起 HTTP 请求"触发清分？
3. 怎样看日志确认清分结果正确？

> 结论先给出：**当前仓库只有一个可执行 `main`（`DemoApplication`，纯命令行），没有任何 HTTP 服务端**（无 Spring/Web 依赖，无 `HttpServer`/`Controller`）。所以"直接 curl 一个接口"目前打不通，需先按第 4 节用命令行触发清分、看控制台与日志文件；如果确实需要 HTTP 方式，按第 6 节加一个约 80 行的 JDK 内置 `HttpServer` 入口（附录 A 的代码已在本机实测跑通）。演示程序已接入 Log4j2，日志同时写控制台和 `logs/` 下的滚动文件。

---

## 1. 可启动入口清单

| 入口 | 位置 | 是否有 `main` | 启动方式 | 作用 |
| --- | --- | --- | --- | --- |
| `DemoApplication` | `simulators` | 是（唯一） | `mvn ... exec:java` / IDE / `java -cp` | 一次性演示：行内转账、支行往来、跨行 RTGS、9 笔轧差 |
| 4 个集成测试类 | `integration-tests/src/test` | 否 | `mvn test -Dtest=...` | 以断言方式验证清分、结算、对账、路由 |
| 各模块单元测试 | `<module>/src/test` | 否 | `mvn test` | 验证轧差算法、账务、账户等 |
| `CentralBankSimulator` 等 5 个模拟器 | `simulators` | 否 | 不能单独启动 | 只能被 `SimulationContext` / 业务代码调用 |
| `SimulationContext` | `simulators` | 否 | 不能单独启动 | 演示环境装配（目录、清算账户、各服务） |

模拟器类没有 `main`，不能 `java -cp ... CentralBankSimulator`；它们只是普通门面类。

集成测试与清分相关的是：

- `ClearingSettlementReconciliationIntegrationTest`：9 笔支付轧差成 2 笔 → DNS 结算 → 对账差异（最贴近"清分功能"）。
- `InterbankSettlementIntegrationTest`：跨行 RTGS / DNS。
- `IntraBankInterBranchIntegrationTest`：行内转账与支行往来。
- `DirectoryRoutingIntegrationTest`：BIN / CNAPS / BIC 路由。

---

## 2. 环境与构建

- JDK 17（实测 17.0.12）
- Maven 3.9+（实测 3.9.11）

首次运行先安装各个模块到本地仓库：

```bash
mvn -B -q -DskipTests install
```

这一步是必须的：`simulators` 依赖其他 14 个模块的构建产物。若跳过 `install` 直接在 `simulators` 里 `exec:java`，会因解析不到同版本 SNAPSHOT 依赖而失败。

> 注意：`DemoApplication` 的类注释里写的 `mvn -q -pl simulators -am exec:java` **实际会失败**。加 `-am` 后 `exec:java` 会在父 POM 和其他模块上各执行一次，报
> `An exception occurred while executing the Java class. com.banking.clearing.simulator.DemoApplication`。
> 正确做法是"先 `install`，再只用 `-pl simulators`"，见下节。

### 2.1 配置文件

机构、支行、BIN、清算账户、演示账户、金额、批次与 9 笔清分指令都不再写死在 Java 里，
统一从 `clearing.properties` 读取，默认文件为
`platform-common/src/main/resources/clearing.properties`（UTF-8）。

加载顺序：

1. 系统属性 `-Dclearing.config=<文件路径>` 指定的外部文件；
2. 否则使用 classpath 上的默认文件。

```bash
mvn -B -q -pl simulators exec:java "-Dclearing.config=D:/clearing/config/clearing.properties"
```

常用键：

| 键 | 说明 |
| --- | --- |
| `bank.codes` / `bank.<code>.*` | 机构目录：全称、简称、CNAPS 类别、BIC |
| `bin.prefixes` / `bin.<prefix>.*` | 卡 BIN、发卡行、卡类型、国家 |
| `cnaps.codes` | CNAPS 联行号 |
| `branch.codes` / `branch.<id>.*` | 支行目录：所属银行、名称、CNAPS、BIC |
| `simulation.banks` / `simulation.bank.<code>.*` | 演示清算账户的所属支行与初始流动性 |
| `simulation.rtgsThreshold` | `SimulationContext.create()` 的默认 RTGS 阈值 |
| `db.path` | SQLite 数据库文件，默认 `data/clearing.db` |
| `db.recreate` | 启动时是否先删除业务表重建；默认 `false`，保留历史 |
| `demo.*` | 演示账户、交易、批次与清分指令 |

键缺失或金额/整数格式非法时启动即抛 `ConfigurationException`，异常信息包含键名与配置来源，不会静默回退到默认值。
完整键表见[详细设计](detailed-design.md)第 14 节。

> 仓库中的 `data/clearing.db` 已包含一次完整演示数据。直接重跑会因账户号/交易号已存在而按幂等规则拒绝，
> 请加 `-Ddb.recreate=true` 清库重来，或用 `-Ddb.path=data/other.db` 另起一库。

---

## 3. 启动方式

### 3.1 Maven（推荐）

```bash
mvn -B -q -DskipTests install
mvn -B -q -pl simulators exec:java -Ddb.recreate=true
```

`simulators/pom.xml` 已把 `exec-maven-plugin` 的 `mainClass` 配置为 `com.banking.clearing.simulator.DemoApplication`，所以不需要再写 `-Dexec.mainClass`。

### 3.2 IDE

在 IDEA 中打开 `simulators/src/main/java/com/banking/clearing/simulator/DemoApplication.java`，直接 Run `main` 方法即可；模块依赖由 Maven 导入自动处理。

### 3.3 纯 java 命令（不经过 Maven exec 插件）

先 `mvn -B -q -DskipTests install` 完成编译。由于引入了 Log4j2，classpath 里必须带上 `log4j-api` 和 `log4j-core`，最省事的方式是让 Maven 生成依赖 classpath：

```powershell
mvn -B -q -pl simulators dependency:build-classpath "-Dmdep.outputFile=cp.txt"
$cp = (Get-Content cp.txt -Raw).Trim() + ";simulators\target\classes"
java -Ddb.recreate=true -cp "$cp" com.banking.clearing.simulator.DemoApplication
```

```cmd
:: cmd.exe 下等价写法（先执行上面的 build-classpath 生成 cp.txt）
set /p DEPCP=<cp.txt
java -cp "%DEPCP%;simulators\target\classes" com.banking.clearing.simulator.DemoApplication
```

只拼接各模块 `target/classes` 的旧做法会因为缺 `log4j-api` 报 `NoClassDefFoundError: org/apache/logging/log4j/Logger`。

### 3.4 运行测试入口

```bash
# 只跑清分相关系列测试（依赖已 install，所以不再加 -am）
mvn -B -pl integration-tests test -Dtest=ClearingSettlementReconciliationIntegrationTest

# 全部集成测试（首次可用 -am 顺带编译依赖模块）
mvn -B -pl integration-tests -am test

# 只跑清分引擎单测
mvn -B -pl clearing-engine -am test
```

注意：`-Dtest=类名` 与 `-am` 同时使用时，没有该测试类的模块（如 `platform-common`）会报
`No tests matching pattern "..." were executed!` 并中断构建。两种规避方式：去掉 `-am`，或追加
`-Dsurefire.failIfNoSpecifiedTests=false`。

测试结果看 `integration-tests/target/surefire-reports/*.txt`（或 `TEST-*.xml`）。测试默认不输出日志，通过/失败以断言为准。

---

## 4. 用命令行触发清分并看日志

### 4.1 日志去向与滚动规则

`DemoApplication` 已从 `System.out.println` 改为 Log4j2，同一份日志同时写控制台和文件：

- 配置文件：`simulators/src/main/resources/log4j2.xml`
- 当前文件：`logs/clearing-demo.log`
- 数据文件：`data/clearing.db`（SQLite，随仓库跟踪；`db.path` 可改）
- 滚动文件：`logs/clearing-demo-<日期>-<序号>.log.gz`，例如 `clearing-demo-2026-12-10-1.log.gz`
- 滚动条件：跨天（`TimeBasedTriggeringPolicy`，每天 0 点）或当前文件超过 50 MB（`SizeBasedTriggeringPolicy`）
- 序号规则：`%i` 按天从 1 递增；同一天最多保留 100 个
- 清理规则：超过 30 天的历史文件自动删除
- 目录覆盖：`-Dlog.dir=D:/clearing-logs`
- 行格式：`%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%t] %c{1} [%X{traceId}] - %msg%n`

运行命令（日志文件自动生成，不需要重定向；仓库库已有数据，加 `-Ddb.recreate=true`）：

```bash
mvn -B -q -pl simulators exec:java -Ddb.recreate=true
```

```powershell
# 自定义日志目录（PowerShell 下 -D 参数要加引号）
mvn -B -q -pl simulators exec:java "-Dlog.dir=D:/clearing-logs"
```

实时跟踪日志：

```powershell
Get-Content logs\clearing-demo.log -Tail 20 -Wait
```

只需保存 Maven 自身输出时，可继续用 `mvn -B -l build.log -pl simulators exec:java`。

### 4.2 实测输出（节选，时间戳与 traceId 每次不同）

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

### 4.3 清分日志逐行解读

| 日志事件 | 含义 | 判断标准 |
| --- | --- | --- |
| `intra-bank transfer settled` | 行内转账后两个客户账户余额 | `fromBalance=99000.00`、`toBalance=51000.00`，合计不变（150000） |
| `inter-branch transfer settled` | 北京支行内部往来头寸 | 转出 500，`netPosition=-500.00 CNY` |
| `interbank payment settled` | 跨行支付路由与结算结果 | `channel=INTERBANK_RTGS`、`status=SETTLED`、`amount=10000.00 CNY` |
| `central bank settlement accounts` | 央行清算账户余额 | 1000000-10000=990000；2000000+10000=2010000 |
| `multilateral clearing completed` 的 `grossAmount` | 9 笔指令的全额合计（30+20+25+10+5+15+10+20+5） | 应为 140.00 |
| `instructions=9` | 参与清分的支付指令笔数 | 应为 9 |
| `settlementTransfers=2` | 多边轧差后需要实际划拨的笔数 | 应为 2 |
| `savedTransfers=7` | 相比逐笔全额节省的笔数（9-2） | 应为 7 |
| `settlement instruction generated` | 最终结算指令明细 | 两笔合计 80.00，等于净付方 ICBC 的 80.00 |
| `clearing demo finished` | 正常收尾 | 出现该行说明全流程无异常；异常时会输出 `clearing demo failed` 并带堆栈 |
| `sqlite database ready` | 打开/创建 SQLite 库 | `path` 与预期一致；第一次跑可用 `recreate=true` |
| `clearing batch persisted` | 批次、指令、净头寸与划拨指令已入库 | `instructions=9`、`netPositions=3`、`settlementInstructions=2` |

### 4.4 手工校验（不看代码也能判断对不对）

1. 各家净头寸：ICBC = -80、CCB = +55、BOC = +25，三者相加必须为 0。
2. 划拨总额 = 净付方应付合计 = 80.00，与两笔结算指令之和一致。
3. 清算账户变动只由 RTGS 产生（演示脚本未对轧差批次做 DNS 结算），所以只应看到 ±10000。

### 4.5 只看清分相关行

```powershell
Select-String -Path logs\clearing-demo.log -Pattern 'multilateral clearing|settlement instruction|interbank payment'
```

```cmd
findstr /C:"multilateral clearing" /C:"settlement instruction" /C:"interbank payment" logs\clearing-demo.log
```

### 4.6 日志规范要点

- **参数化输出**：`LOG.info("... amount={}", amount)`，不拼字符串，级别被关闭时不产生格式化开销。
- **结构化字段**：业务键统一用 `key=value`（`batchId`、`transactionId`、`amount`、`channel`、`status`），便于 ELK/Loki 正则提取与检索。
- **链路标识**：`traceId` 放入 MDC（`ThreadContext`），日志模板用 `%X{traceId}` 输出；接入 HTTP 后可换成请求 ID 或报文流水号。
- **固定字段**：时间、级别、线程、类名、traceId、消息，顺序固定，机器可解析。
- **异常处理**：捕获后 `LOG.error("...", e)` 保留堆栈，不 `printStackTrace`；演示入口失败时记录 error 后原样抛出，交给进程退出码体现。
- **避免敏感信息**：账号、姓名、证件号等不写日志；本演示只使用 `ICBC-BJ-ALICE` 这类演示账号。
- **生产差异**：真实系统通常再把文件 appender 包一层 `Async`（或直接输出到采集端），并把级别调到 `warn` 以上；本演示为便于观察保持 `info` 同步落盘。

---

## 5. 验证更多清分场景

- **改数据**：改 `clearing.properties` 里的 `demo.instruction.P1.*`（机构与金额）、`demo.accounts` 或 `simulation.bank.*.liquidity`，重跑对比 `settlementTransfers` / `savedTransfers` 是否随之变化；建议复制一份配置用 `-Dclearing.config` 指向它，避免改动默认值。
- **重新跑一轮**：账务默认保留历史，同一账户号/交易号再次写入会被幂等规则拒绝（`DuplicateTransactionException`）。加 `-Ddb.recreate=true` 清库重来，或用 `-Ddb.path=data/other.db` 另起一库。
- **验证落库**：`data/clearing.db` 里 `ledger_account`、`journal_entry`、`posting`、`settlement_account`、`clearing_batch` 等表都有数据，表结构见[数据库设计](database-design.md)第 0 节。
- **换算法结果**：`ClearingEngine` 同时提供 `calculateBilateral(...)`（双边）和 `clearMultilateral(...)`（多边），可自行用 `LOG.info` 输出对比。
- **含结算与对账的完整链路**：跑 `ClearingSettlementReconciliationIntegrationTest`，它把 2 笔划拨真正落到清算账户（ICBC 999920 / CCB 2000055 / BOC 2000025），并验证 1 笔金额不符、1 笔缺失。
- 演示环境是**纯内存**的：进程退出后账户余额、批次全部清空，重复运行结果一致，不需要清理数据库。

---

## 6. 用 HTTP 请求触发清分

### 6.1 为什么现在 curl 不通

- 全部 `pom.xml` 没有 `spring-boot-starter-web`、Jetty、Undertow 等任何 Web 容器依赖。
- 源码中没有 `HttpServer`、`ServerSocket`、`@RestController`。
- 唯一 `main` 执行完就退出，不会监听端口。

因此"发 HTTP 请求 → 看清分日志"需要先补一个 HTTP 入口。下面给的是零新增依赖的最小方案（JDK 自带 `com.sun.net.httpserver.HttpServer`）。

### 6.2 最小改造：新增 `ClearingHttpServer`

1. 新建文件 `simulators/src/main/java/com/banking/clearing/simulator/ClearingHttpServer.java`，内容见附录 A。
2. 重新编译：`mvn -B -q -DskipTests install`
3. 启动（端口 8080，可自定义）：

```bash
mvn -B -q -pl simulators exec:java "-Dexec.mainClass=com.banking.clearing.simulator.ClearingHttpServer" "-Dexec.args=8080"
```

PowerShell 里 `-D` 参数必须加引号，否则会报 `Unknown lifecycle phase ".mainClass=..."`。

或者用第 3.3 节的 `$cp` 方式直接跑，启动更快：

```powershell
java -cp "$cp" com.banking.clearing.simulator.ClearingHttpServer 8080
```

启动成功会打印（Log4j2，同一行也会写入 `logs/clearing-demo.log`）：

```text
2026-12-10 12:05:59.828 INFO  [main] ClearingHttpServer [startup] - http server started: port=8080, endpoint=POST /clearing/batch?batchId=...
```

### 6.3 发起请求

```bash
# 健康检查
curl http://localhost:8080/health

# 触发一次多边轧差清分
curl -X POST "http://localhost:8080/clearing/batch?batchId=HTTP-TEST-1"
```

实测响应：

```json
{"status":"UP"}
```

```json
{"batchId":"HTTP-TEST-1","gross":"60.00 CNY","transfers":2,"saved":1,"instructions":[{"from":"ICBC","to":"BOC","amount":"30.00 CNY"},{"from":"ICBC","to":"CCB","amount":"20.00 CNY"}]}
```

> Windows 自带的是 `curl.exe`。若在 PowerShell 里只写 `curl` 被解析成 `Invoke-WebRequest` 别名，请改用 `curl.exe`。

### 6.4 看日志确认清分执行

服务端控制台会输出（实测，同时落盘到 `logs/clearing-demo.log`）：

```text
2026-12-10 12:05:59.828 INFO  [main] ClearingHttpServer [startup] - http server started: port=18084, endpoint=POST /clearing/batch?batchId=...
2026-12-10 12:06:03.006 INFO  [HTTP-Dispatcher] ClearingHttpServer [HTTP-TEST-2] - request received: method=POST, path=/clearing/batch, batchId=HTTP-TEST-2
2026-12-10 12:06:03.018 INFO  [HTTP-Dispatcher] ClearingHttpServer [HTTP-TEST-2] - batch cleared: batchId=HTTP-TEST-2, grossAmount=60.00 CNY, instructions=3, settlementTransfers=2, savedTransfers=1
2026-12-10 12:06:03.019 INFO  [HTTP-Dispatcher] ClearingHttpServer [HTTP-TEST-2] - settlement instruction generated: debtorBank=ICBC, creditorBank=BOC, amount=30.00 CNY
2026-12-10 12:06:03.020 INFO  [HTTP-Dispatcher] ClearingHttpServer [HTTP-TEST-2] - settlement instruction generated: debtorBank=ICBC, creditorBank=CCB, amount=20.00 CNY
```

判断要点：

- 有 `request received` → HTTP 已经打进来。
- `batchId` 与请求参数一致，且 `[HTTP-TEST-2]` 这段 traceId 也等于 batchId → 参数绑定与链路标识都正确。
- `instructions=3 / settlementTransfers=2` → 轧差生效（3 笔压成 2 笔）。
- 两笔 `settlement instruction generated` 合计 50.00 = ICBC 净付（30+20），说明净额守恒。

后台运行（日志由 Log4j2 写文件，无需重定向）：

```powershell
$p = Start-Process java -ArgumentList '-cp',"$cp",'com.banking.clearing.simulator.ClearingHttpServer','8080' -PassThru
# 用完停止
Stop-Process -Id $p.Id
```

### 6.5 说明与边界

- 这个入口是**为本地验证新增的**，仓库当前并不存在，属于示例代码，不参与 `mvn verify`。
- 日志同样走 Log4j2：HTTP 线程名为 `HTTP-Dispatcher`，`traceId` 取请求的 `batchId`，与 `DemoApplication` 的日志格式、滚动策略完全一致。
- 没有鉴权、限流、参数校验（`batchId` 直接取自 query string），只适合本机演示，不要暴露到公网或共享网络。
- 批次数据在内存中，重启即丢失；若要接真实报文（ISO 20022 / 银联 / 网联格式），应在 `ClearingInstruction` 之前增加报文解析与校验层。
- 如果后续要长期提供 HTTP 能力，建议正式引入 Spring Boot Web 并用 `@RestController` + `@Service` 包装 `ClearingEngine`，而不是继续用 `HttpServer`。

---

## 7. 常见问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `An exception occurred while executing the Java class ... DemoApplication` | 用了 `-pl simulators -am exec:java`，`exec` 在父 POM/其他模块也执行了 | 先 `mvn -DskipTests install`，再 `mvn -pl simulators exec:java` |
| `Unknown lifecycle phase ".mainClass=..."` | PowerShell 把 `-Dexec.mainClass=...` 拆开了 | 给整个参数加引号：`"-Dexec.mainClass=..."` |
| `Could not resolve dependencies ... 1.0.0-SNAPSHOT` | 没有先 `install` 兄弟模块 | 执行 `mvn -B -q -DskipTests install` |
| `NoClassDefFoundError: com/banking/clearing/...` | 手写 `java -cp` 时漏了模块的 `target/classes` | 用 3.3 节的 `$cp` 自动拼接 |
| `curl` 没有返回 / 连接被拒绝 | 只启动了 `DemoApplication`（无端口），或端口被占用 | 启动 `ClearingHttpServer`；换端口并 `netstat -ano | findstr 8080` 排查 |
| 控制台中文乱码 | Windows 代码页不是 UTF-8 | `chcp 65001`，或加 `-Dfile.encoding=UTF-8` |
| 找不到 `target/classes` | 从未编译 | 先 `mvn -B -q -DskipTests install` |
| 日志文件没有生成 | 工作目录不可写，或 `log.dir` 指到了不存在的盘符 | 检查 `logs/` 权限，或用 `-Dlog.dir=D:/可写目录` 指定 |
| 日志里 traceId 是空的 `[]` | 当前线程未设置 MDC | 业务入口调用 `ThreadContext.put("traceId", ...)`，HTTP 示例见附录 A |

---

## 附录 A：`ClearingHttpServer.java`（实测可运行）

```java
package com.banking.clearing.simulator;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

/**
 * 可选：用 JDK 内置 HttpServer 暴露清分入口，便于用 curl 触发并观察日志。
 * 仅用于本地演示，无鉴权、无限流。
 */
public final class ClearingHttpServer {

    private static final Logger LOG = LogManager.getLogger(ClearingHttpServer.class);

    private ClearingHttpServer() {
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        SimulationContext context = SimulationContext.create();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/health", exchange -> {
            respond(exchange, 200, "{\"status\":\"UP\"}");
            exchange.close();
        });

        server.createContext("/clearing/batch", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            String batchId = query == null || query.isBlank()
                    ? "HTTP-BATCH-1" : query.replace("batchId=", "");
            ThreadContext.put("traceId", batchId);
            try {
                LOG.info("request received: method={}, path={}, batchId={}",
                        exchange.getRequestMethod(), exchange.getRequestURI().getPath(), batchId);

                ClearingResult result = context.clearingEngine().clearMultilateral(batchId, List.of(
                        instruction("P1", "ICBC", "CCB", "30.00"),
                        instruction("P2", "ICBC", "BOC", "20.00"),
                        instruction("P3", "CCB", "BOC", "10.00")));

                LOG.info("batch cleared: batchId={}, grossAmount={}, instructions={}, "
                                + "settlementTransfers={}, savedTransfers={}",
                        result.batchId(), result.grossAmount(), result.instructionCount(),
                        result.settlementTransferCount(), result.savedTransfers());
                result.settlementInstructions().forEach(instruction -> LOG.info(
                        "settlement instruction generated: debtorBank={}, creditorBank={}, amount={}",
                        instruction.debtorBank(), instruction.creditorBank(), instruction.amount()));

                respond(exchange, 200, toJson(result));
            } catch (RuntimeException e) {
                LOG.error("batch clearing failed: batchId={}", batchId, e);
                respond(exchange, 500, "{\"error\":\"" + e.getMessage() + "\"}");
            } finally {
                ThreadContext.remove("traceId");
                exchange.close();
            }
        });

        server.start();
        ThreadContext.put("traceId", "startup");
        LOG.info("http server started: port={}, endpoint=POST /clearing/batch?batchId=...", port);
        ThreadContext.remove("traceId");
    }

    private static void respond(HttpExchange exchange, int status, String payload) throws IOException {
        byte[] body = payload.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    private static String toJson(ClearingResult result) {
        StringBuilder json = new StringBuilder()
                .append("{\"batchId\":\"").append(result.batchId())
                .append("\",\"gross\":\"").append(result.grossAmount())
                .append("\",\"transfers\":").append(result.settlementTransferCount())
                .append(",\"saved\":").append(result.savedTransfers())
                .append(",\"instructions\":[");
        List<SettlementInstruction> instructions = result.settlementInstructions();
        for (int i = 0; i < instructions.size(); i++) {
            SettlementInstruction instruction = instructions.get(i);
            json.append(i == 0 ? "" : ",")
                    .append("{\"from\":\"").append(instruction.debtorBank())
                    .append("\",\"to\":\"").append(instruction.creditorBank())
                    .append("\",\"amount\":\"").append(instruction.amount()).append("\"}");
        }
        return json.append("]}").toString();
    }

    private static ClearingInstruction instruction(String id, String debtor,
                                                   String creditor, String amount) {
        return new ClearingInstruction(id, BankId.of(debtor), BankId.of(creditor),
                Money.cny(amount), "HTTP-" + id, LocalDate.now());
    }
}
```

该代码不引入任何新依赖：`com.sun.net.httpserver` 属于 JDK 模块 `jdk.httpserver`，`log4j-api` / `log4j-core` 已在 `simulators/pom.xml` 中声明；日志同样受 `log4j2.xml` 的滚动与清理策略约束。`traceId` 取请求的 `batchId`，便于按批次检索整条清分链路。

> 为突出 HTTP 装配，示例里 3 笔指令仍内联；正式接入时应像 `DemoApplication` 一样从 `clearing.properties` 读取（`demo.instruction.*` 或独立业务配置），不要把报文数据写进 Controller。


