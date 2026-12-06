package com.banking.clearing.crossborder;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.routing.Channel;
import java.time.Instant;

/** 跨境支付受理回执。 */
public record CrossBorderPaymentReceipt(TransactionId transactionId, Channel channel,
                                        String messageId, BankId targetBank, Money amount,
                                        String reference, Instant acceptedAt) {
}
