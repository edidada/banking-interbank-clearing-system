package com.banking.clearing.simulator;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.interbank.InterbankPaymentCommand;
import com.banking.clearing.interbank.InterbankPaymentReceipt;
import com.banking.clearing.interbranch.BranchPosition;
import com.banking.clearing.interbranch.InterBranchTransferCommand;
import com.banking.clearing.intrabank.TransferCommand;
import java.time.LocalDate;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

/**
 * 命令行演示：行内转账、支行往来、跨行 RTGS 与多边轧差。
 *
 * <p>运行：{@code mvn -q -pl simulators exec:java} 或通过 IDE 启动。</p>
 *
 * <p>日志输出到控制台与 {@code logs/clearing-demo.log}，滚动规则见
 * {@code simulators/src/main/resources/log4j2.xml}。</p>
 */
public final class DemoApplication {

    private static final Logger LOG = LogManager.getLogger(DemoApplication.class);

    private DemoApplication() {
    }

    public static void main(String[] args) {
        ThreadContext.put("traceId", "demo-" + Long.toHexString(System.currentTimeMillis()));
        long startedAt = System.nanoTime();
        try {
            LOG.info("clearing demo started");
            runDemo();
            LOG.info("clearing demo finished, elapsedMs={}",
                    (System.nanoTime() - startedAt) / 1_000_000);
        } catch (RuntimeException e) {
            LOG.error("clearing demo failed, elapsedMs={}",
                    (System.nanoTime() - startedAt) / 1_000_000, e);
            throw e;
        } finally {
            ThreadContext.clearAll();
        }
    }

    private static void runDemo() {
        SimulationContext context = SimulationContext.create(Money.cny("5000.00"));
        AccountId icbcBeijing = AccountId.of("ICBC-BJ-ALICE");
        AccountId icbcShanghai = AccountId.of("ICBC-SH-BOB");
        AccountId ccbBeijing = AccountId.of("CCB-BJ-CAROL");

        context.openCustomerAccount(icbcBeijing.value(), BankId.of("ICBC"),
                BranchId.of("ICBC-BJ-001"), Money.cny("100000.00"));
        context.openCustomerAccount(icbcShanghai.value(), BankId.of("ICBC"),
                BranchId.of("ICBC-SH-001"), Money.cny("50000.00"));
        context.openCustomerAccount(ccbBeijing.value(), BankId.of("CCB"),
                BranchId.of("CCB-BJ-001"), Money.cny("50000.00"));

        context.intraBankTransferService().transfer(new TransferCommand(
                TransactionId.of("DEMO-INTRA-1"), icbcBeijing, icbcShanghai,
                Money.cny("1000.00"), "same bank, same/different branch"));
        LOG.info("intra-bank transfer settled: transactionId={}, from={}, to={}, amount={}, "
                        + "fromBalance={}, toBalance={}",
                TransactionId.of("DEMO-INTRA-1"), icbcBeijing, icbcShanghai, Money.cny("1000.00"),
                context.ledger().balance(icbcBeijing), context.ledger().balance(icbcShanghai));

        context.interBranchAccountingService().transfer(new InterBranchTransferCommand(
                TransactionId.of("DEMO-IB-1"), icbcBeijing, icbcShanghai,
                Money.cny("500.00"), "inter-branch transfer"));
        BranchPosition position = context.interBranchAccountingService()
                .position(BranchId.of("ICBC-BJ-001"));
        LOG.info("inter-branch transfer settled: transactionId={}, branch={}, dueFrom={}, "
                        + "dueTo={}, netPosition={}",
                TransactionId.of("DEMO-IB-1"), position.branch(), position.dueFrom(),
                position.dueTo(), position.netPosition());

        InterbankPaymentReceipt receipt = context.interbankTransferService().pay(
                InterbankPaymentCommand.of(TransactionId.of("DEMO-RTGS-1"), icbcBeijing,
                        ccbBeijing, Money.cny("10000.00")));
        LOG.info("interbank payment settled: transactionId={}, channel={}, status={}, amount={}, "
                        + "sourceBank={}, targetBank={}, settlementId={}",
                receipt.transactionId(), receipt.channel(), receipt.status(), receipt.amount(),
                receipt.sourceBank(), receipt.targetBank(), receipt.settlementId());
        LOG.info("central bank settlement accounts: ICBC={}, CCB={}",
                context.settlementAccountBook().balance(BankId.of("ICBC")),
                context.settlementAccountBook().balance(BankId.of("CCB")));

        ClearingResult result = context.clearingEngine().clearMultilateral("DEMO-NET-1", List.of(
                instruction("P1", "ICBC", "CCB", "30.00"),
                instruction("P2", "ICBC", "BOC", "20.00"),
                instruction("P3", "ICBC", "CCB", "25.00"),
                instruction("P4", "CCB", "BOC", "10.00"),
                instruction("P5", "BOC", "ICBC", "5.00"),
                instruction("P6", "ICBC", "BOC", "15.00"),
                instruction("P7", "CCB", "ICBC", "10.00"),
                instruction("P8", "BOC", "CCB", "20.00"),
                instruction("P9", "ICBC", "BOC", "5.00")));
        LOG.info("multilateral clearing completed: batchId={}, grossAmount={}, instructions={}, "
                        + "settlementTransfers={}, savedTransfers={}",
                result.batchId(), result.grossAmount(), result.instructionCount(),
                result.settlementTransferCount(), result.savedTransfers());
        result.settlementInstructions().forEach(instruction -> LOG.info(
                "settlement instruction generated: batchId={}, debtorBank={}, creditorBank={}, "
                        + "amount={}", result.batchId(), instruction.debtorBank(),
                instruction.creditorBank(), instruction.amount()));
    }

    private static ClearingInstruction instruction(String id, String debtor, String creditor,
                                                   String amount) {
        return new ClearingInstruction(id, BankId.of(debtor), BankId.of(creditor),
                Money.cny(amount), "DEMO-" + id, LocalDate.now());
    }
}
