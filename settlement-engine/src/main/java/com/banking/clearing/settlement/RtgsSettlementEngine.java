package com.banking.clearing.settlement;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * RTGS 实时全额结算：逐笔检查付款行清算账户可用余额并立即划拨。
 */
public final class RtgsSettlementEngine {

    private final SettlementAccountBook accountBook;

    public RtgsSettlementEngine(SettlementAccountBook accountBook) {
        this.accountBook = accountBook;
    }

    public SettlementReceipt settle(SettlementInstruction instruction) {
        accountBook.transfer(instruction.debtorBank(), instruction.creditorBank(), instruction.amount());
        return new SettlementReceipt(instruction.id(), instruction.batchId(),
                instruction.debtorBank(), instruction.creditorBank(), instruction.amount(),
                SettlementStatus.SETTLED, Instant.now());
    }

    public List<SettlementReceipt> settle(List<SettlementInstruction> instructions) {
        List<SettlementReceipt> receipts = new ArrayList<>(instructions.size());
        for (SettlementInstruction instruction : instructions) {
            receipts.add(settle(instruction));
        }
        return List.copyOf(receipts);
    }

    public Money availableLiquidity(BankId bank) {
        return accountBook.available(bank);
    }
}
