package com.banking.clearing.simulator;

import com.banking.clearing.crossborder.CrossBorderPaymentCommand;
import com.banking.clearing.crossborder.CrossBorderPaymentReceipt;
import com.banking.clearing.crossborder.CrossBorderTransferService;

/** CIPS 跨境人民币模拟器。 */
public final class CipsSimulator {

    private final CrossBorderTransferService crossBorderTransferService;

    public CipsSimulator(CrossBorderTransferService crossBorderTransferService) {
        this.crossBorderTransferService = crossBorderTransferService;
    }

    public CrossBorderPaymentReceipt send(CrossBorderPaymentCommand command) {
        return crossBorderTransferService.accept(command);
    }
}
