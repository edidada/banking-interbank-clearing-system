package com.banking.clearing.liquidity;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;

/**
 * 银行清算流动性头寸。
 *
 * @param surplus 可用余额 - 最低要求；负数表示缺口
 */
public record LiquidityPosition(BankId bank, Money balance, Money reserved, Money available,
                                Money minimumRequired, Money surplus) {

    public boolean breached() {
        return surplus.isNegative();
    }
}
