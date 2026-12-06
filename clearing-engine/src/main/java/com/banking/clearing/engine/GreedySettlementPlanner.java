package com.banking.clearing.engine;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 使用最大堆/最小堆的贪心净额划拨规划器。
 *
 * <p>每次取出最大净付银行与最大净收银行，划拨两者绝对值的较小者，
 * 直至所有头寸归零。该策略显著减少实际资金划拨笔数，
 * 结果确定性地按金额、银行代码排序。</p>
 */
public final class GreedySettlementPlanner {

    private static final Comparator<Position> DEBTOR_ORDER =
            Comparator.comparing(Position::amount)
                    .thenComparing(position -> position.bank().value());

    private static final Comparator<Position> CREDITOR_ORDER =
            Comparator.comparing(Position::amount).reversed()
                    .thenComparing(position -> position.bank().value());

    public List<SettlementInstruction> plan(String batchId, Map<BankId, Money> netPositions,
                                            LocalDate valueDate) {
        if (netPositions == null || netPositions.isEmpty()) {
            return List.of();
        }
        String currency = netPositions.values().iterator().next().currency();
        BigDecimal total = netPositions.values().stream()
                .map(Money::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() != 0) {
            throw new IllegalArgumentException("net positions must sum to zero: " + total);
        }

        PriorityQueue<Position> debtors = new PriorityQueue<>(DEBTOR_ORDER);
        PriorityQueue<Position> creditors = new PriorityQueue<>(CREDITOR_ORDER);
        netPositions.forEach((bank, amount) -> {
            if (!currency.equals(amount.currency())) {
                throw new IllegalArgumentException("net positions must use one currency");
            }
            if (amount.isNegative()) {
                debtors.add(new Position(bank, amount.amount()));
            } else if (amount.isPositive()) {
                creditors.add(new Position(bank, amount.amount()));
            }
        });

        List<SettlementInstruction> instructions = new ArrayList<>();
        int sequence = 0;
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            Position debtor = debtors.poll();
            Position creditor = creditors.poll();
            BigDecimal transfer = debtor.amount().abs().min(creditor.amount());
            if (transfer.signum() <= 0) {
                throw new IllegalStateException("non-positive settlement transfer");
            }
            sequence++;
            instructions.add(new SettlementInstruction(
                    "SI-" + batchId + "-" + sequence,
                    debtor.bank(),
                    creditor.bank(),
                    Money.of(transfer, currency),
                    batchId,
                    valueDate));

            BigDecimal remainingDebt = debtor.amount().add(transfer);
            BigDecimal remainingCredit = creditor.amount().subtract(transfer);
            if (remainingDebt.signum() != 0) {
                debtors.add(new Position(debtor.bank(), remainingDebt));
            }
            if (remainingCredit.signum() != 0) {
                creditors.add(new Position(creditor.bank(), remainingCredit));
            }
        }

        if (!debtors.isEmpty() || !creditors.isEmpty()) {
            throw new IllegalStateException("unable to settle all net positions");
        }
        return instructions;
    }

    private record Position(BankId bank, BigDecimal amount) {
    }
}
