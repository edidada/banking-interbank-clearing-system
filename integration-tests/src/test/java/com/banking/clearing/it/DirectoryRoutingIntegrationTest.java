package com.banking.clearing.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.crossborder.CrossBorderPaymentCommand;
import com.banking.clearing.crossborder.CrossBorderPaymentReceipt;
import com.banking.clearing.routing.Channel;
import com.banking.clearing.routing.PaymentRequest;
import com.banking.clearing.routing.RouteDecision;
import com.banking.clearing.simulator.SimulationContext;
import com.banking.clearing.simulator.UnionPaySimulator;
import org.junit.jupiter.api.Test;

class DirectoryRoutingIntegrationTest {

    @Test
    void resolvesBinCnapsBicAndRoutesCardCrossBorderPayments() {
        SimulationContext context = SimulationContext.create();
        UnionPaySimulator unionPay = new UnionPaySimulator(context.binRegistry());

        assertEquals(BankId.of("ICBC"),
                unionPay.resolveIssuer("6222021234567890").orElseThrow());
        assertTrue(unionPay.authorize("6225881234567890", Money.cny("99.00")));
        assertEquals("102100000001", context.branchDirectory()
                .require(BranchId.of("ICBC-BJ-001")).cnaps().value());

        RouteDecision cardRoute = context.routingEngine().route(PaymentRequest.card(
                TransactionId.of("IT-CARD-1"), BankId.of("CCB"), Money.cny("88.00"),
                "6225881234567890"));
        assertEquals(Channel.CARD_UNIONPAY, cardRoute.channel());
        assertEquals(BankId.of("CMB"), cardRoute.targetBank());

        CrossBorderPaymentReceipt cips = context.crossBorderTransferService().accept(
                new CrossBorderPaymentCommand(TransactionId.of("IT-CIPS-1"), BankId.of("ICBC"),
                        BankId.of("BOC"), Money.cny("100.00"), "BKCHCNBJ", "CN", "INV-1"));
        assertEquals(Channel.CROSS_BORDER_CIPS, cips.channel());

        CrossBorderPaymentReceipt swift = context.crossBorderTransferService().accept(
                new CrossBorderPaymentCommand(TransactionId.of("IT-SWIFT-1"), BankId.of("ICBC"),
                        BankId.of("BOC"), Money.of("100.00", "USD"), "BKCHCNBJ", "US", "INV-2"));
        assertEquals(Channel.CROSS_BORDER_SWIFT, swift.channel());
        assertTrue(swift.messageId().startsWith("SWIFT-"));
    }

    @Test
    void monitorsLiquidityAgainstMinimumRequirement() {
        SimulationContext context = SimulationContext.create();
        context.liquidityManagementService().setMinimumRequired(BankId.of("ICBC"),
                Money.cny("500000.00"));

        assertEquals(Money.cny("500000.00"),
                context.liquidityManagementService().position(BankId.of("ICBC")).surplus());
        assertEquals(Money.cny("-100000.00"),
                context.liquidityManagementService().projectPayment(BankId.of("ICBC"),
                        Money.cny("600000.00")).surplus());
    }
}
