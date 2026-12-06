package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 多边净额轧差引擎。
 */
public final class MultilateralNettingEngine {

    private final GreedySettlementPlanner planner;

    public MultilateralNettingEngine() {
        this(new GreedySettlementPlanner());
    }

    public MultilateralNettingEngine(GreedySettlementPlanner planner) {
        this.planner = planner;
    }

    public ClearingResult clear(String batchId, List<ClearingInstruction> instructions) {
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("batch id must not be blank");
        }
        if (instructions == null || instructions.isEmpty()) {
            throw new IllegalArgumentException("clearing batch must not be empty");
        }
        BilateralNettingCalculator.requireSingleCurrency(instructions);
        requireUniqueInstructionIds(instructions);

        String currency = instructions.get(0).amount().currency();
        Map<BankId, BigDecimal> net = new TreeMap<>();
        BigDecimal gross = BigDecimal.ZERO;
        LocalDate valueDate = instructions.get(0).valueDate();
        for (ClearingInstruction instruction : instructions) {
            net.merge(instruction.debtorBank(), instruction.amount().amount().negate(), BigDecimal::add);
            net.merge(instruction.creditorBank(), instruction.amount().amount(), BigDecimal::add);
            gross = gross.add(instruction.amount().amount());
            if (instruction.valueDate().isAfter(valueDate)) {
                valueDate = instruction.valueDate();
            }
        }

        Map<BankId, Money> netPositions = new LinkedHashMap<>();
        net.forEach((bank, amount) -> netPositions.put(bank, Money.of(amount, currency)));

        List<SettlementInstruction> settlement = planner.plan(batchId, netPositions, valueDate);
        return new ClearingResult(batchId, instructions.size(), Money.of(gross, currency),
                netPositions, settlement, Instant.now());
    }

    private void requireUniqueInstructionIds(List<ClearingInstruction> instructions) {
        long distinct = instructions.stream().map(ClearingInstruction::id).distinct().count();
        if (distinct != instructions.size()) {
            throw new IllegalArgumentException("duplicate clearing instruction id in batch");
        }
    }
}
