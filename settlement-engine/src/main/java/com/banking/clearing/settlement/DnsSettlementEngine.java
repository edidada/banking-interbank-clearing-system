package com.banking.clearing.settlement;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import java.time.Instant;
import java.util.List;

/**
 * DNS/多边净额批量结算。
 *
 * <p>使用净头寸一次性、原子地更新所有参与行清算账户。任意一家银行流动性不足，
 * 整批不落账，进入排队或由流动性管理模块补足后再结算。</p>
 */
public final class DnsSettlementEngine {

    private final SettlementAccountBook accountBook;

    public DnsSettlementEngine(SettlementAccountBook accountBook) {
        this.accountBook = accountBook;
    }

    public SettlementBatchReceipt settle(ClearingResult clearingResult) {
        accountBook.settleNetPositions(clearingResult.netPositions());
        Instant settledAt = Instant.now();
        List<SettlementReceipt> receipts = clearingResult.settlementInstructions().stream()
                .map(instruction -> receipt(instruction, settledAt))
                .toList();
        return new SettlementBatchReceipt(clearingResult.batchId(),
                clearingResult.instructionCount(),
                receipts.size(),
                clearingResult.totalSettlementAmount(),
                receipts,
                settledAt);
    }

    private SettlementReceipt receipt(SettlementInstruction instruction, Instant settledAt) {
        return new SettlementReceipt(instruction.id(), instruction.batchId(),
                instruction.debtorBank(), instruction.creditorBank(), instruction.amount(),
                SettlementStatus.SETTLED, settledAt);
    }

    public Money availableLiquidity(BankId bank) {
        return accountBook.available(bank);
    }
}
