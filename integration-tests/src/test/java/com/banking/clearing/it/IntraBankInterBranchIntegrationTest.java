package com.banking.clearing.it;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.interbranch.BranchPosition;
import com.banking.clearing.interbranch.InterBranchTransferCommand;
import com.banking.clearing.intrabank.TransferCommand;
import com.banking.clearing.simulator.SimulationContext;
import org.junit.jupiter.api.Test;

class IntraBankInterBranchIntegrationTest {

    @Test
    void intraBankAndInterBranchTransfersKeepTotalDepositsStable() {
        SimulationContext context = SimulationContext.create();
        AccountId beijing = AccountId.of("ICBC-BJ-ALICE");
        AccountId shanghai = AccountId.of("ICBC-SH-BOB");
        context.openCustomerAccount(beijing.value(), BankId.of("ICBC"),
                BranchId.of("ICBC-BJ-001"), Money.cny("10000.00"));
        context.openCustomerAccount(shanghai.value(), BankId.of("ICBC"),
                BranchId.of("ICBC-SH-001"), Money.cny("5000.00"));

        context.intraBankTransferService().transfer(new TransferCommand(
                TransactionId.of("IT-INTRA-1"), beijing, shanghai,
                Money.cny("1000.00"), "intra-bank transfer"));

        assertEquals(Money.cny("9000.00"), context.ledger().balance(beijing));
        assertEquals(Money.cny("6000.00"), context.ledger().balance(shanghai));

        context.interBranchAccountingService().transfer(new InterBranchTransferCommand(
                TransactionId.of("IT-IB-1"), beijing, shanghai,
                Money.cny("500.00"), "inter-branch transfer"));

        assertEquals(Money.cny("8500.00"), context.ledger().balance(beijing));
        assertEquals(Money.cny("6500.00"), context.ledger().balance(shanghai));
        assertEquals(Money.cny("15000.00"),
                context.ledger().balance(beijing).add(context.ledger().balance(shanghai)));

        BranchPosition beijingPosition = context.interBranchAccountingService()
                .position(BranchId.of("ICBC-BJ-001"));
        BranchPosition shanghaiPosition = context.interBranchAccountingService()
                .position(BranchId.of("ICBC-SH-001"));
        assertEquals(Money.cny("500.00"), beijingPosition.dueTo());
        assertEquals(Money.cny("-500.00"), beijingPosition.netPosition());
        assertEquals(Money.cny("500.00"), shanghaiPosition.dueFrom());
        assertEquals(Money.cny("500.00"), shanghaiPosition.netPosition());
    }
}
