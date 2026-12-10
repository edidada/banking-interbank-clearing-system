# 术语：BIN（发卡行识别码）

## 1. 一句话定义

BIN（Bank Identification Number，发卡行识别码）是银行卡号前 6～8 位数字，用来标识这张卡由哪家机构发行，
是卡支付路由里"看到卡号就知道找谁"的第一层判断依据，标准来自 ISO/IEC 7812。

## 2. 在支付链路中的作用

一笔卡支付进来时，收单侧还没拿到发卡行的任何报文，只有卡号。系统先取卡号前缀匹配 BIN 表：

1. 命中 BIN → 得到发卡行（本项目为 `BankId`）；
2. 未命中 → 直接拒绝，不能"猜"发卡行；
3. 路由优先级里卡 BIN 排在最前：**卡 BIN → 行内 → 跨境 → 国内 RTGS / DNS**。

之所以放在最前，是因为卡交易走银联/网联通道，与对公 RTGS/DNS 是两套不同的清算安排，
不能用金额阈值或行号去推断。

## 3. 编码结构与示例

| 卡号 | 前缀 | 发卡行 | 卡类型 |
| --- | --- | --- | --- |
| `6222021234567890` | `622202` | ICBC | DEBIT |
| `622700 1234 5678 9012` | `622700` | CCB | DEBIT |
| `6216610000000000` | `621661` | BOC | CREDIT |
| `6229991234567890` | `622999` | 未登记 | 拒绝 |

- 前缀是数字，长度 6～8 位；本项目允许用区间表达（`rangeFrom`～`rangeTo`），也支持 8 位 BIN。
- 匹配规则是**最长前缀优先**：先按区间长度倒序，再按起始值排序，取第一个命中项。
  因此 8 位 BIN 会覆盖同前缀的 6 位 BIN，符合卡组织"更精确的 BIN 优先"的实际行为。

## 4. 本项目的实现

| 位置 | 作用 |
| --- | --- |
| `bank-directory/.../BinEntry.java` | 一条 BIN 区间：起止前缀、发卡行、卡类型、国家；`matches()` 去空格并校验 6～19 位数字 |
| `bank-directory/.../BinRegistry.java` | 注册表；`lookup()` 返回最长匹配，`resolveIssuer()` 只取发卡行 |
| `simulators/.../UnionPaySimulator.java` | 模拟银联授权：金额为正且能解析发卡行即通过 |
| `payment-routing-engine/.../PaymentRoutingEngine.java` | 有卡号时优先走 `CARD_UNIONPAY` 路由 |
| `platform-common/.../clearing.properties` | 数据来源：`bin.prefixes` 列前缀，`bin.<prefix>.*` 给发卡行/卡类型/国家 |

配置示例：

```properties
bin.prefixes=622202,622848,621661,622700,622260,622588
bin.622202.issuer=ICBC
bin.622202.cardType=DEBIT
bin.622202.country=CN
```

装配逻辑在 `BinRegistry.from(ClearingConfig)`，卡类型非法会抛 `ConfigurationException`，
不会静默降级成 `UNKNOWN`。

## 5. 如何验证

```bash
mvn -B -pl bank-directory -am test -Dtest=BankDirectoryTest#prefersLongestBinPrefix
mvn -B -pl payment-routing-engine -am test -Dtest=PaymentRoutingEngineTest
```

`BankDirectoryTest#prefersLongestBinPrefix` 用 `622202` 与 `62220200-62220209` 两个条目，
验证 8 位区间命中 CCB、6 位命中 ICBC——这就是"最长前缀优先"。

## 6. 与相邻概念的区别

| 概念 | 定位对象 | 示例 | 用途 |
| --- | --- | --- | --- |
| BIN | 发卡机构（卡产品） | `622202` | 卡交易路由、授权 |
| 卡号 | 一张具体的卡 | `6222021234567890` | 交易主体，含 BIN + 个人标识 + 校验位 |
| CNAPS 联行号 | 对公网点/分支机构 | `102100000001` | 对公跨行报文收报行 |
| SWIFT BIC | 跨境报文接收机构 | `ICBKCNBJ` | 跨境支付 |

BIN 只能定位"哪家银行发的卡"，定位不到具体账户；账户要由发卡行在授权报文里再解析。

## 7. 生产环境注意事项

- BIN 表由卡组织（银联、网联、VISA、Mastercard）下发，有版本与生效日期，不能手写死。
- 8 位 BIN 已是主流，新系统不要假设只有 6 位。
- 卡号还需 Luhn 校验、有效期、CVV 等校验，本项目只做 BIN 路由，不实现完整卡交易。
- BIN 冲突（同一前缀多家机构）要按卡组织规则和优先级处理，本项目用"最长前缀 + 注册顺序"简化。
- 真实授权是联机报文往返，本项目 `UnionPaySimulator` 只是同步返回布尔值。

相关文档：[业务背景](business-background.md)、[启动与清分验证](run-and-verify-clearing.md)。