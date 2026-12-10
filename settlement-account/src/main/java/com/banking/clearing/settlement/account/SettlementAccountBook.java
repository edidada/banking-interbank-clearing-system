package com.banking.clearing.settlement.account;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 中央银行存款准备金/清算账户账簿抽象。
 *
 * <p>实现可以是内存（{@link InMemorySettlementAccountBook}）或 SQLite
 * （{@code SqliteSettlementAccountBook}），业务服务只依赖本接口。</p>
 */
public interface SettlementAccountBook {

    SettlementAccount open(BankId bank, Money openingBalance);

    SettlementAccount open(BankId bank);

    Optional<SettlementAccount> find(BankId bank);

    SettlementAccount require(BankId bank);

    Money available(BankId bank);

    Money balance(BankId bank);

    List<SettlementAccount> accounts();

    /** RTGS 逐笔实时划拨。 */
    void transfer(BankId from, BankId to, Money amount);

    /** DNS/多边净额批量结算：净头寸合计必须为零，任意一家流动性不足则整批不生效。 */
    void settleNetPositions(Map<BankId, Money> netPositions);

    String currency();
}