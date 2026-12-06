package com.banking.clearing.simulator;

import com.banking.clearing.engine.ClearingEngine;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.settlement.SettlementBatchReceipt;
import com.banking.clearing.settlement.SettlementEngine;
import java.util.List;

/** 网联/小额批量清算模拟器：多边轧差后 DNS 结算。 */
public final class NuccSimulator {

    private final ClearingEngine clearingEngine;
    private final SettlementEngine settlementEngine;

    public NuccSimulator(ClearingEngine clearingEngine, SettlementEngine settlementEngine) {
        this.clearingEngine = clearingEngine;
        this.settlementEngine = settlementEngine;
    }

    public ClearingResult clear(String batchId, List<ClearingInstruction> instructions) {
        return clearingEngine.clearMultilateral(batchId, instructions);
    }

    public SettlementBatchReceipt clearAndSettle(String batchId,
                                                 List<ClearingInstruction> instructions) {
        return settlementEngine.settleDns(clear(batchId, instructions));
    }
}
