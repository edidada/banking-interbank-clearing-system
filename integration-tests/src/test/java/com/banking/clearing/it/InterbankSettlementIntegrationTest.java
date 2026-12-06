package com.banking.clearing.it;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.interbank.DnsBatchResult;
import com.banking.clearing.interbank.InterbankPaymentCommand;
import com.banking.clearing.interbank.InterbankPaymentReceipt;
import com.banking.clearing.interbank.PaymentStatus;
import com.banking.clearing.routing.Channel;
import com.banking.clearing.simulator.SimulationContext;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InterbankSettlementIntegrationTest {

    private static final AccountId ICBC_CUSTOMER = AccountId.of("ICBC-CUST-1");
    private static final AccountId CCB_CUSTOMER = AccountId.of("CCB-CUST-1");

    @Test
    void rtgsThenDnsMovesFundsAcrossBanksAndCentralBankAccounts() {
        SimulationContext context = SimulationContext.create(Money.cny("500.00"));
        context.openCustomerAccount(ICBC_CUSTOMER.value(), BankId.of("ICBC"),
                BranchId.of("ICBC-BJ-001"), Money.cny("10000.00"));
        context.openCustomerAccount(CCB_CUSTOMER.value(), BankId.of("CCB"),
                BranchId.of("CCB-BJ-001"), Money.cny("5000.00"));

        InterbankPaymentReceipt rtgs = context.interbankTransferService().pay(
                InterbankPaymentCommand.of(TransactionId.of("IT-RTGS-1"), ICBC_CUSTOMER,
                        CCB_CUSTOMER, Money.cny("1000.00")));

        assertEquals(Channel.INTERBANK_RTGS, rtgs.channel());
        assertEquals(PaymentStatus.SETTLED, rtgs.status());
        assertEquals(Money.cny("9000.00"), context.ledger().balance(ICBC_CUSTOMER));
        assertEquals(Money.cny("6000.00"), context.ledger().balance(CCB_CUSTOMER));
        assertEquals(Money.cny("999000.00"),
                context.settlementAccountBook().balance(BankId.of("ICBC")));
        assertEquals(Money.cny("2001000.00"),
                context.settlementAccountBook().balance(BankId.of("CCB")));
        assertEquals(Money.cny("999000.00"),
                context.ledger().balance(AccountId.of("CB-DUE-FROM:ICBC")));
        assertEquals(Money.cny("2001000.00"),
                context.ledger().balance(AccountId.of("CB-DUE-FROM:CCB")));

        InterbankPaymentReceipt pending = context.interbankTransferService().pay(
                new InterbankPaymentCommand(TransactionId.of("IT-DNS-1"), ICBC_CUSTOMER,
                        CCB_CUSTOMER, Money.cny("100.00"), "REF-DNS-1",
                        LocalDate.of(2026, 12, 6), "DNS-20261206"));

        assertEquals(Channel.INTERBANK_DNS, pending.channel());
        assertEquals(PaymentStatus.PENDING, pending.status());
        assertEquals(Money.cny("100.00"),
                context.interbankTransferService().reservedDebit(ICBC_CUSTOMER));

        DnsBatchResult batch = context.interbankTransferService().flushDns("DNS-20261206");

        assertEquals(PaymentStatus.SETTLED, batch.paymentReceipts().get(0).status());
        assertEquals(Money.cny("8900.00"), context.ledger().balance(ICBC_CUSTOMER));
        assertEquals(Money.cny("6100.00"), context.ledger().balance(CCB_CUSTOMER));
        assertEquals(Money.cny("998900.00"),
                context.settlementAccountBook().balance(BankId.of("ICBC")));
        assertEquals(Money.cny("2001100.00"),
                context.settlementAccountBook().balance(BankId.of("CCB")));
        assertEquals(0, context.interbankTransferService().pendingPaymentCount("DNS-20261206"));
    }
}
