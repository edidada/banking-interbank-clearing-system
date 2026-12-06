package com.banking.clearing.interbank;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.routing.Channel;
import java.time.Instant;

/** 跨行支付回执。 */
public record InterbankPaymentReceipt(TransactionId transactionId, Channel channel,
                                      PaymentStatus status, BankId sourceBank, BankId targetBank,
                                      Money amount, String settlementId, String batchId,
                                      Instant processedAt) {
}
