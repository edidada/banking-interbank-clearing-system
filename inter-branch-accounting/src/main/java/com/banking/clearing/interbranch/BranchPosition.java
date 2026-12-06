package com.banking.clearing.interbranch;

import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.money.Money;

/**
 * 支行内部往来头寸。
 *
 * @param netPosition 应收 - 应付；正数表示该支行净应收，负数表示净应付
 */
public record BranchPosition(BranchId branch, Money dueFrom, Money dueTo, Money netPosition) {
}
