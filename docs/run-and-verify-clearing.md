# 启动入口、HTTP 请求与清分日志验证指南

本文回答三个问题：

1. 仓库里哪些 `main` 函数/入口可以直接启动？
2. 怎样"发起 HTTP 请求"触发清分？
3. 怎样看日志确认清分结果正确？

> 结论先给出：**当前仓库只有一个可执行 `main`（`DemoApplication`，纯命令行），没有任何 HTTP 服务端**（无 Spring/Web 依赖，无 `HttpServer`/`Controller`）。所以"直接 curl 一个接口"目前打不通，需先按第 4 节用命令行触发清分、看控制台输出；如果确实需要 HTTP 方式，按第 6 节加一个约 80 行的 JDK 内置 `HttpServer` 入口（附录 A 的代码已在本机实测跑通）。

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

这一步是必须的：`simulators` 依赖其他 13 个模块的构建产物。若跳过 `install` 直接在 `simulators` 里 `exec:java`，会因解析不到同版本 SNAPSHOT 依赖而失败。

> 注意：`DemoApplication` 的类注释里写的 `mvn -q -pl simulators -am exec:java` **实际会失败**。加 `-am` 后 `exec:java` 会在父 POM 和其他模块上各执行一次，报
> `An exception occurred while executing the Java class. com.banking.clearing.simulator.DemoApplication`。
> 正确做法是"先 `install`，再只用 `-pl simulators`"，见下节。

---

## 3. 启动方式

### 3.1 Maven（推荐）

```bash
mvn -B -q -DskipTests install
mvn -B -q -pl simulators exec:java
```

`simulators/pom.xml` 已把 `exec-maven-plugin` 的 `mainClass` 配置为 `com.banking.clearing.simulator.DemoApplication`，所以不需要再写 `-Dexec.mainClass`。

### 3.2 IDE

在 IDEA 中打开 `simulators/src/main/java/com/banking/clearing/simulator/DemoApplication.java`，直接 Run `main` 方法即可；模块依赖由 Maven 导入自动处理。

### 3.3 纯 java 命令（不经过 Maven exec 插件）

先 `mvn -B -q -DskipTests install` 完成编译，然后在仓库根目录执行：

```powershell
$cp = (Get-ChildItem -Recurse -Directory -Filter classes |
       Where-Object { $_.FullName -match '\\target\\classes$' } |
       ForEach-Object { $_.FullName }) -join ';'
java -cp "$cp" com.banking.clearing.simulator.DemoApplication
```

```cmd
:: cmd.exe 下等价写法
java -cp "simulators\target\classes;platform-common\target\classes;bank-directory\target\classes;ledger-engine\target\classes;payment-routing-engine\target\classes;intra-bank-transfer\target\classes;inter-branch-accounting\target\classes;clearing-engine\target\classes;settlement-account\target\classes;settlement-engine\target\classes;liquidity-management\target\classes;reconciliation-engine\target\classes;interbank-transfer\target\classes;cross-border-transfer\target\classes" com.banking.clearing.simulator.DemoApplication
```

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

测试结果看 `integration-tests/target/surefire-reports/*.txt`（或 `TEST-*.xml`）。测试默认不打印 `System.out`，通过/失败以断言为准。

---

## 4. 用命令行触发清分并看"日志"

### 4.1 运行并把输出落盘

项目没有引入 logback/slf4j，所谓"日志"就是 `System.out` 控制台输出。建议重定向保存，便于比对：

```powershell
# PowerShell：* 把所有流写入文件，同时用 Tee-Object 在屏幕回显
mvn -B -q -pl simulators exec:java *>&1 | Tee-Object -FilePath demo.log
```

```cmd
:: cmd.exe
mvn -B -q -pl simulators exec:java > demo.log 2>&1
```

若要连 Maven 自身的构建日志一起保存：

```bash
mvn -B -l build.log -pl simulators exec:java
```

### 4.2 实测输出（可直接对照）

```text
[intra-bank] ICBC Beijing = 99000.00 CNY, ICBC Shanghai = 51000.00 CNY
[inter-branch] Beijing position = BranchPosition[branch=ICBC-BJ-001, dueFrom=0.00 CNY, dueTo=500.00 CNY, netPosition=-500.00 CNY]
[RTGS] INTERBANK_RTGS SETTLED amount=10000.00 CNY
[settlement] ICBC = 990000.00 CNY, CCB = 2010000.00 CNY
[netting] gross=140.00 CNY, instructions=9, transfers=2, saved=7
  ICBC -> CCB 55.00 CNY
  ICBC -> BOC 25.00 CNY
```

### 4.3 清分日志逐行解读

| 输出 | 含义 | 判断标准 |
| --- | --- | --- |
| `[intra-bank]` | 行内转账后两个客户账户余额 | 合计不变（99000 + 51000 = 150000） |
| `[inter-branch]` | 北京支行内部往来头寸 | 转出 500，`netPosition=-500` |
| `[RTGS] INTERBANK_RTGS SETTLED` | 路由到 RTGS 并实时结算 | 渠道、状态、金额三者一致 |
| `[settlement] ICBC / CCB` | 央行清算账户余额 | 1000000-10000=990000；2000000+10000=2010000 |
| `[netting] gross=140.00` | 9 笔指令的全额合计（30+20+25+10+5+15+10+20+5） | 应为 140.00 |
| `instructions=9` | 参与清分的支付指令笔数 | 应为 9 |
| `transfers=2` | 多边轧差后需要实际划拨的笔数 | 应为 2 |
| `saved=7` | 相比逐笔全额节省的笔数（9-2） | 应为 7 |
| `ICBC -> CCB 55.00` / `ICBC -> BOC 25.00` | 最终结算指令明细 | 合计 80.00，等于净付方 ICBC 的 80.00 |

### 4.4 手工校验（不看代码也能判断对不对）

1. 各家净头寸：ICBC = -80、CCB = +55、BOC = +25，三者相加必须为 0。
2. 划拨总额 = 净付方应付合计 = 80.00，与两笔结算指令之和一致。
3. 清算账户变动只由 RTGS 产生（演示脚本未对轧差批次做 DNS 结算），所以只应看到 ±10000。

### 4.5 只看清分相关行

```powershell
Select-String -Path demo.log -Pattern 'netting|->|RTGS|settlement'
```

```cmd
findstr /R /C:"netting" /C:"RTGS" /C:"settlement" /C:"->" demo.log
```

---

## 5. 验证更多清分场景

- **改数据**：直接改 `DemoApplication` 里 9 条 `instruction("P1", "ICBC", "CCB", "30.00")` 的银行与金额，重跑对比 `transfers` / `saved` 是否随之变化。
- **换算法结果**：`ClearingEngine` 同时提供 `calculateBilateral(...)`（双边）和 `clearMultilateral(...)`（多边），可自行在 main 中打印对比。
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

启动成功会打印：

```text
[server] listening on http://localhost:8080 , try POST /clearing/batch?batchId=HTTP-1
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

服务端控制台会输出（实测）：

```text
[server] listening on http://localhost:8080 , try POST /clearing/batch?batchId=HTTP-1
[clearing] request received, batchId=HTTP-TEST-1
[clearing] batch=HTTP-TEST-1 gross=60.00 CNY instructions=3 transfers=2 saved=1
[clearing] settle ICBC -> BOC 30.00 CNY
[clearing] settle ICBC -> CCB 20.00 CNY
```

判断要点：

- 有 `request received` → HTTP 已经打进来。
- `batchId` 与请求参数一致 → 参数绑定正确。
- `instructions=3 / transfers=2` → 轧差生效（3 笔压成 2 笔）。
- `settle` 明细合计 50.00 = ICBC 净付（30+20），说明净额守恒。

后台运行并落盘日志：

```powershell
$p = Start-Process java -ArgumentList '-cp',"$cp",'com.banking.clearing.simulator.ClearingHttpServer','8080' `
     -PassThru -RedirectStandardOutput clearing.log -RedirectStandardError clearing.err
# 用完停止
Stop-Process -Id $p.Id
```

### 6.5 说明与边界

- 这个入口是**为本地验证新增的**，仓库当前并不存在，属于示例代码，不参与 `mvn verify`。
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

---

## 附录 A：`ClearingHttpServer.java`（实测可运行）

```java
package com.banking.clearing.simulator;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 可选：用 JDK 内置 HttpServer 暴露清分入口，便于用 curl 触发并观察日志。
 * 仅用于本地演示，无鉴权、无限流。
 */
public final class ClearingHttpServer {

    private ClearingHttpServer() {
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        SimulationContext context = SimulationContext.create();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/health", exchange -> {
            byte[] body = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/clearing/batch", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            String batchId = query == null || query.isBlank()
                    ? "HTTP-BATCH-1" : query.replace("batchId=", "");
            System.out.println("[clearing] request received, batchId=" + batchId);

            ClearingResult result = context.clearingEngine().clearMultilateral(batchId, List.of(
                    instruction("P1", "ICBC", "CCB", "30.00"),
                    instruction("P2", "ICBC", "BOC", "20.00"),
                    instruction("P3", "CCB", "BOC", "10.00")));

            System.out.println("[clearing] batch=" + batchId
                    + " gross=" + result.grossAmount()
                    + " instructions=" + result.instructionCount()
                    + " transfers=" + result.settlementTransferCount()
                    + " saved=" + result.savedTransfers());
            result.settlementInstructions().forEach(i -> System.out.println(
                    "[clearing] settle " + i.debtorBank() + " -> " + i.creditorBank()
                            + " " + i.amount()));

            StringBuilder json = new StringBuilder()
                    .append("{\"batchId\":\"").append(result.batchId())
                    .append("\",\"gross\":\"").append(result.grossAmount())
                    .append("\",\"transfers\":").append(result.settlementTransferCount())
                    .append(",\"saved\":").append(result.savedTransfers())
                    .append(",\"instructions\":[");
            List<SettlementInstruction> instructions = result.settlementInstructions();
            for (int i = 0; i < instructions.size(); i++) {
                SettlementInstruction si = instructions.get(i);
                json.append(i == 0 ? "" : ",")
                        .append("{\"from\":\"").append(si.debtorBank())
                        .append("\",\"to\":\"").append(si.creditorBank())
                        .append("\",\"amount\":\"").append(si.amount()).append("\"}");
            }
            json.append("]}");

            byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.start();
        System.out.println("[server] listening on http://localhost:" + port
                + " , try POST /clearing/batch?batchId=HTTP-1");
    }

    private static ClearingInstruction instruction(String id, String debtor,
                                                   String creditor, String amount) {
        return new ClearingInstruction(id, BankId.of(debtor), BankId.of(creditor),
                Money.cny(amount), "HTTP-" + id, LocalDate.now());
    }
}
```

该代码不引入任何新依赖，`simulators/pom.xml` 无需修改；`com.sun.net.httpserver` 属于 JDK 模块 `jdk.httpserver`，classpath 模式默认可用。
