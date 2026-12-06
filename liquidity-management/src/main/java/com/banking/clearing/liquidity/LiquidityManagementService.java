package com.banking.clearing.liquidity;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.settlement.account.SettlementAccount;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 清算流动性监控服务。 */
public final class LiquidityManagementService {

    private final SettlementAccountBook accountBook;
    private final Map<BankId, Money> minimumRequirements = new LinkedHashMap<>();

    public LiquidityManagementService(SettlementAccountBook accountBook) {
        this.accountBook = accountBook;
    }

    public synchronized void setMinimumRequired(BankId bank, Money amount) {
        minimumRequirements.put(bank, amount);
    }

    public synchronized LiquidityPosition position(BankId bank) {
        SettlementAccount account = accountBook.require(bank);
        Money required = minimumRequirements.getOrDefault(bank, Money.zero(account.currency()));
        return new LiquidityPosition(bank, account.balance(), account.reserved(),
                account.available(), required, account.available().subtract(required));
    }

    public synchronized List<LiquidityPosition> positions() {
        return accountBook.accounts().stream().map(account -> position(account.bank())).toList();
    }

    public boolean breached(BankId bank) {
        return position(bank).breached();
    }

    /** 模拟一笔付款后的可用余额与流动性缺口，不实际记账。 */
    public LiquidityPosition projectPayment(BankId bank, Money payment) {
        SettlementAccount account = accountBook.require(bank);
        Money required = minimumRequirements.getOrDefault(bank, Money.zero(account.currency()));
        Money projectedAvailable = account.available().subtract(payment);
        return new LiquidityPosition(bank, account.balance(), account.reserved(),
                projectedAvailable, required, projectedAvailable.subtract(required));
    }
}
