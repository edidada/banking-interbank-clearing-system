package com.banking.clearing.simulator;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.directory.BinEntry;
import com.banking.clearing.directory.BinRegistry;
import java.util.Optional;

/** 银联模拟器：基于卡 BIN 识别发卡行并模拟授权。 */
public final class UnionPaySimulator {

    private final BinRegistry binRegistry;

    public UnionPaySimulator(BinRegistry binRegistry) {
        this.binRegistry = binRegistry;
    }

    public Optional<BankId> resolveIssuer(String cardNumber) {
        return binRegistry.resolveIssuer(cardNumber);
    }

    public Optional<BinEntry> lookup(String cardNumber) {
        return binRegistry.lookup(cardNumber);
    }

    public boolean authorize(String cardNumber, Money amount) {
        return amount.isPositive() && resolveIssuer(cardNumber).isPresent();
    }
}
