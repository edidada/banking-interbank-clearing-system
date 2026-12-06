package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 双边净额轧差。
 *
 * <p>返回值以 {@link BankPair#first()} 的视角表示：正数表示 first 应从 second 收取，
 * 负数表示 first 应向 second 支付。</p>
 */
public final class BilateralNettingCalculator {

    public Map<BankPair, Money> calculate(List<ClearingInstruction> instructions) {
        if (instructions == null || instructions.isEmpty()) {
            return Map.of();
        }
        requireSingleCurrency(instructions);

        Map<BankPair, BigDecimal> net = new TreeMap<>();
        for (ClearingInstruction instruction : instructions) {
            BankPair pair = BankPair.of(instruction.debtorBank(), instruction.creditorBank());
            BigDecimal signed = pair.first().equals(instruction.debtorBank())
                    ? instruction.amount().amount().negate()
                    : instruction.amount().amount();
            net.merge(pair, signed, BigDecimal::add);
        }

        String currency = instructions.get(0).amount().currency();
        Map<BankPair, Money> result = new LinkedHashMap<>();
        net.forEach((pair, amount) -> result.put(pair, Money.of(amount, currency)));
        return result;
    }

    static void requireSingleCurrency(List<ClearingInstruction> instructions) {
        String currency = instructions.get(0).amount().currency();
        for (ClearingInstruction instruction : instructions) {
            if (!currency.equals(instruction.amount().currency())) {
                throw new IllegalArgumentException(
                        "clearing batch must use a single currency: " + currency + " vs "
                                + instruction.amount().currency());
            }
        }
    }

    static Money sumFor(BankId bank, List<ClearingInstruction> instructions) {
        BigDecimal net = BigDecimal.ZERO;
        for (ClearingInstruction instruction : instructions) {
            if (instruction.debtorBank().equals(bank)) {
                net = net.subtract(instruction.amount().amount());
            } else if (instruction.creditorBank().equals(bank)) {
                net = net.add(instruction.amount().amount());
            }
        }
        return Money.of(net, instructions.get(0).amount().currency());
    }
}
