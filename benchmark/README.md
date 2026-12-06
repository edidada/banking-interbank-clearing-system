# 性能基准（预留）

本目录预留 JMH 基准测试。当前 CI 只执行功能测试，不执行性能基准，避免构建时间抖动。

## 计划场景

| 场景 | 输入规模 | 指标 |
| --- | --- | --- |
| BIN 查询 | 10 万条 BIN 区间 | 平均延迟、P99、吞吐 |
| 复式记账 | 1 万 / 10 万凭证 | 每秒凭证数、GC 次数 |
| 双边轧差 | 1 千 / 1 万 / 10 万指令 | 处理时间、内存 |
| 多边净额 | 100 / 1 千 / 1 万银行 | 处理时间、划拨笔数 |
| DNS 结算 | 1 万 / 10 万净头寸 | 批量结算时间 |
| 端到端支付 | 1 万笔跨行支付 | TPS、P99 延迟 |

## 计划工具

- JMH（Java Microbenchmark Harness）
- JFR / async-profiler
- Micrometer + Prometheus（生产化后）

## 运行约定

基准测试独立 profile 运行，例如：

```bash
mvn -Pbenchmark -pl benchmark test
```

具体实现待后续补充。
