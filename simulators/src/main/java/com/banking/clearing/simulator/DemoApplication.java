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
import com.banking.clearing.interbranch.InterBranchTransferCommand;
import com.banking.clearing.intrabank.TransferCommand;
import java.time.LocalDate;
import java.util.List;

/**
 * 命令行演示：行内转账、支行往来、跨行 RTGS 与多边轧差。
 *
 * <p>运行：{@code mvn -q -pl simulators -am exec:java} 或通过 IDE 启动。</p>
 */
public final class DemoApplication {

    private DemoApplication() {
    }

    public static void main(String[] args) {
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
        System.out.println("[intra-bank] ICBC Beijing = "
                + context.ledger().balance(icbcBeijing) + ", ICBC Shanghai = "
                + context.ledger().balance(icbcShanghai));

        context.interBranchAccountingService().transfer(new InterBranchTransferCommand(
                TransactionId.of("DEMO-IB-1"), icbcBeijing, icbcShanghai,
                Money.cny("500.00"), "inter-branch transfer"));
        System.out.println("[inter-branch] Beijing position = "
                + context.interBranchAccountingService().position(BranchId.of("ICBC-BJ-001")));

        InterbankPaymentReceipt receipt = context.interbankTransferService().pay(
                InterbankPaymentCommand.of(TransactionId.of("DEMO-RTGS-1"), icbcBeijing,
                        ccbBeijing, Money.cny("10000.00")));
        System.out.println("[RTGS] " + receipt.channel() + " " + receipt.status()
                + " amount=" + receipt.amount());
        System.out.println("[settlement] ICBC = "
                + context.settlementAccountBook().balance(BankId.of("ICBC"))
                + ", CCB = " + context.settlementAccountBook().balance(BankId.of("CCB")));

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
        System.out.println("[netting] gross=" + result.grossAmount()
                + ", instructions=" + result.instructionCount()
                + ", transfers=" + result.settlementTransferCount()
                + ", saved=" + result.savedTransfers());
        result.settlementInstructions().forEach(instruction -> System.out.println(
                "  " + instruction.debtorBank() + " -> " + instruction.creditorBank()
                        + " " + instruction.amount()));
    }

    private static ClearingInstruction instruction(String id, String debtor, String creditor,
                                                   String amount) {
        return new ClearingInstruction(id, BankId.of(debtor), BankId.of(creditor),
                Money.cny(amount), "DEMO-" + id, LocalDate.now());
    }
}
