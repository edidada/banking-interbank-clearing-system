package com.banking.clearing.simulator;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.settlement.SettlementBatchReceipt;
import com.banking.clearing.settlement.SettlementEngine;
import com.banking.clearing.settlement.SettlementReceipt;
import com.banking.clearing.settlement.account.SettlementAccount;
import com.banking.clearing.settlement.account.SettlementAccountBook;

/** 中央银行模拟器：清算账户开立与结算。 */
public final class CentralBankSimulator {

    private final SettlementAccountBook accountBook;
    private final SettlementEngine settlementEngine;

    public CentralBankSimulator(SettlementAccountBook accountBook) {
        this.accountBook = accountBook;
        this.settlementEngine = new SettlementEngine(accountBook);
    }

    public SettlementAccount openAccount(BankId bank, Money openingBalance) {
        return accountBook.open(bank, openingBalance);
    }

    public SettlementReceipt settleRtgs(SettlementInstruction instruction) {
        return settlementEngine.settleRtgs(instruction);
    }

    public SettlementBatchReceipt settleDns(ClearingResult clearingResult) {
        return settlementEngine.settleDns(clearingResult);
    }

    public Money settlementBalance(BankId bank) {
        return accountBook.balance(bank);
    }

    public SettlementAccountBook accountBook() {
        return accountBook;
    }
}
