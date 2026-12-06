package com.banking.clearing.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.directory.BankDirectory;
import com.banking.clearing.directory.BinRegistry;
import com.banking.clearing.directory.SwiftBicDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentRoutingEngineTest {

    private PaymentRoutingEngine engine;

    @BeforeEach
    void setUp() {
        engine = new PaymentRoutingEngine(
                BankDirectory.withDefaultBanks(),
                BinRegistry.withDefaultBins(),
                SwiftBicDirectory.withDefaultBics());
    }

    @Test
    void routesIntraBankBeforeAmountRules() {
        RouteDecision decision = engine.route(PaymentRequest.domestic(
                TransactionId.of("T1"), BankId.of("ICBC"), BankId.of("ICBC"), Money.cny("9999999.00")));

        assertEquals(Channel.INTRA_BANK, decision.channel());
    }

    @Test
    void routesDomesticByRtgsThreshold() {
        assertEquals(Channel.INTERBANK_DNS, engine.route(PaymentRequest.domestic(
                TransactionId.of("T2"), BankId.of("ICBC"), BankId.of("CCB"), Money.cny("999999.99"))).channel());
        assertEquals(Channel.INTERBANK_RTGS, engine.route(PaymentRequest.domestic(
                TransactionId.of("T3"), BankId.of("ICBC"), BankId.of("CCB"), Money.cny("1000000.00"))).channel());
    }

    @Test
    void resolvesCardBinToIssuer() {
        RouteDecision decision = engine.route(PaymentRequest.card(
                TransactionId.of("T4"), BankId.of("CCB"), Money.cny("88.00"), "6225881234567890"));

        assertEquals(Channel.CARD_UNIONPAY, decision.channel());
        assertEquals(BankId.of("CMB"), decision.targetBank());
    }

    @Test
    void routesCrossBorderByCurrency() {
        assertEquals(Channel.CROSS_BORDER_CIPS, engine.route(PaymentRequest.crossBorder(
                TransactionId.of("T5"), BankId.of("ICBC"), BankId.of("BOC"),
                Money.cny("100.00"), "BKCHCNBJ", "CN")).channel());
        assertEquals(Channel.CROSS_BORDER_SWIFT, engine.route(PaymentRequest.crossBorder(
                TransactionId.of("T6"), BankId.of("ICBC"), BankId.of("BOC"),
                Money.of("100.00", "USD"), "BKCHCNBJ", "US")).channel());
    }

    @Test
    void rejectsUnknownCardBin() {
        assertThrows(ValidationException.class, () -> engine.route(PaymentRequest.card(
                TransactionId.of("T7"), BankId.of("CCB"), Money.cny("88.00"), "0000001234567890")));
    }
}
