package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 多边净额清分结果。
 *
 * @param netPositions 正数为净收，负数为净付
 */
public record ClearingResult(String batchId, int instructionCount, Money grossAmount,
                             Map<BankId, Money> netPositions,
                             List<SettlementInstruction> settlementInstructions,
                             Instant clearedAt) {

    public ClearingResult {
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("batch id must not be blank");
        }
        if (instructionCount < 0 || grossAmount == null || clearedAt == null) {
            throw new IllegalArgumentException("invalid clearing result");
        }
        netPositions = Map.copyOf(netPositions);
        settlementInstructions = List.copyOf(settlementInstructions);
    }

    public int settlementTransferCount() {
        return settlementInstructions.size();
    }

    /** 轧差后实际需要划拨的资金总额（所有付款方向）。 */
    public Money totalSettlementAmount() {
        return settlementInstructions.stream()
                .map(SettlementInstruction::amount)
                .reduce(Money.zero(grossAmount.currency()), Money::add);
    }

    /** 相比逐笔全额结算减少的划拨笔数。 */
    public int savedTransfers() {
        return instructionCount - settlementInstructions.size();
    }
}
