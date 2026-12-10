# 文档索引

| 文档 | 内容 |
| --- | --- |
| [业务背景](business-background.md) | BIN、行内/跨行清算、CNAPS、SWIFT BIC、银行软件系统 |
| [总体架构](architecture.md) | 目标、上下文、分层、模块、运行时、质量属性、演进 |
| [概要设计](high-level-design.md) | 角色、用例、限界上下文、路由、时序、状态机、规则 |
| [详细设计](detailed-design.md) | 类结构、接口、不变量、算法、并发、配置、扩展点 |
| [数据库设计](database-design.md) | 表结构、索引、约束、事务模式、分区、数据质量 |
| [账务规则](accounting-rules.md) | 科目、借贷方向、行内/支行/跨行分录、冲正、日终校验 |
| [清分算法](clearing-algorithms.md) | 双边/多边轧差、贪心划拨、9→2 示例、复杂度、边界 |
| [一致性设计](consistency-design.md) | 幂等、Saga、补偿、Outbox/Inbox、故障矩阵、对账 |
| [测试说明](testing.md) | 测试分层、58 个测试、运行方式、新增测试指南 |
| [启动与清分验证](run-and-verify-clearing.md) | 可启动入口、日志配置与滚动、HTTP 触发、清分日志核对 |
| [演示日志解读](demo-log-explained.md) | 一次完整演示的逐行含义、字段格式、账务核对与异常日志 |
| [术语：BIN](glossary-bin.md) | 发卡行识别码、最长前缀匹配、卡交易路由 |
| [术语：联行号](glossary-cnaps.md) | CNAPS 12 位行号结构、网点定位与行号目录 |
| [术语：机构代码](glossary-bank-code.md) | 内部 ID、行别代码、SWIFT BIC 的分工与边界 |
| [术语：账户余额](glossary-account-balance.md) | 借贷方向、账面余额与可用余额、冻结 |
| [术语：清算安排](glossary-clearing-arrangement.md) | 清算与结算、RTGS/DNS、轧差、时点与流动性 |
| [功能清单与生产环境差异](feature-list-and-production-gap.md) | 仓库功能边界，与工行生产环境系统逐维度对比及演进建议 |

外部参考：

- 仓库根目录 [README](../README.md)
- [GitHub Actions CI](../.github/workflows/ci.yml)
- [性能基准说明](../benchmark/README.md)
- [混沌测试说明](../chaos-tests/README.md)


