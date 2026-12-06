package com.banking.clearing.crossborder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.directory.BankDirectory;
import com.banking.clearing.directory.BinRegistry;
import com.banking.clearing.directory.SwiftBicDirectory;
import com.banking.clearing.routing.Channel;
import com.banking.clearing.routing.PaymentRoutingEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CrossBorderTransferServiceTest {

    private CrossBorderTransferService service;

    @BeforeEach
    void setUp() {
        service = new CrossBorderTransferService(new PaymentRoutingEngine(
                BankDirectory.withDefaultBanks(),
                BinRegistry.withDefaultBins(),
                SwiftBicDirectory.withDefaultBics()));
    }

    @Test
    void generatesCipsMessageForCny() {
        CrossBorderPaymentReceipt receipt = service.accept(new CrossBorderPaymentCommand(
                TransactionId.of("CB-1"), BankId.of("ICBC"), BankId.of("BOC"),
                Money.cny("100.00"), "BKCHCNBJ", "CN", "INV-1"));

        assertEquals(Channel.CROSS_BORDER_CIPS, receipt.channel());
        assertEquals("CIPS-CB-1-INV-1", receipt.messageId());
        assertTrue(receipt.acceptedAt() != null);
    }

    @Test
    void generatesSwiftMessageForUsd() {
        CrossBorderPaymentReceipt receipt = service.accept(new CrossBorderPaymentCommand(
                TransactionId.of("CB-2"), BankId.of("ICBC"), BankId.of("BOC"),
                Money.of("100.00", "USD"), "BKCHCNBJ", "US", "INV-2"));

        assertEquals(Channel.CROSS_BORDER_SWIFT, receipt.channel());
        assertEquals("SWIFT-CB-2-INV-2", receipt.messageId());
    }
}
