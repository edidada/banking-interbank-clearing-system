package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.util.List;
import java.util.Map;

/** 清分引擎门面，暴露双边与多边两种能力。 */
public final class ClearingEngine {

    private final BilateralNettingCalculator bilateralCalculator;
    private final MultilateralNettingEngine multilateralEngine;

    public ClearingEngine() {
        this(new BilateralNettingCalculator(), new MultilateralNettingEngine());
    }

    public ClearingEngine(BilateralNettingCalculator bilateralCalculator,
                          MultilateralNettingEngine multilateralEngine) {
        this.bilateralCalculator = bilateralCalculator;
        this.multilateralEngine = multilateralEngine;
    }

    public Map<BankPair, Money> calculateBilateral(List<ClearingInstruction> instructions) {
        return bilateralCalculator.calculate(instructions);
    }

    public ClearingResult clearMultilateral(String batchId, List<ClearingInstruction> instructions) {
        return multilateralEngine.clear(batchId, instructions);
    }

    public Map<BankId, Money> netPositions(List<ClearingInstruction> instructions) {
        return multilateralEngine.clear("PREVIEW", instructions).netPositions();
    }
}
