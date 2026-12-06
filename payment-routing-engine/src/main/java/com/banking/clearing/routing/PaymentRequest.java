package com.banking.clearing.routing;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.util.Locale;
import java.util.Objects;

/**
 * 路由输入。
 *
 * @param cardNumber 卡交易时提供，用于 BIN 识别发卡行
 * @param targetBic  跨境支付时提供的 SWIFT BIC，可为空
 */
public record PaymentRequest(TransactionId transactionId, BankId sourceBank, BankId targetBank,
                             Money amount, String sourceAccount, String targetAccount,
                             String cardNumber, String targetBic, boolean crossBorder,
                             String countryCode) {

    public PaymentRequest {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourceBank, "sourceBank");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("payment amount must be positive");
        }
        if (targetBank == null && (cardNumber == null || cardNumber.isBlank())) {
            throw new IllegalArgumentException("either targetBank or cardNumber is required");
        }
        if (targetBic != null && !targetBic.isBlank()) {
            targetBic = targetBic.toUpperCase(Locale.ROOT);
        }
        if (countryCode != null && !countryCode.isBlank()) {
            countryCode = countryCode.toUpperCase(Locale.ROOT);
        }
    }

    public static PaymentRequest domestic(TransactionId transactionId, BankId sourceBank,
                                          BankId targetBank, Money amount) {
        return new PaymentRequest(transactionId, sourceBank, targetBank, amount,
                null, null, null, null, false, "CN");
    }

    public static PaymentRequest card(TransactionId transactionId, BankId sourceBank,
                                      Money amount, String cardNumber) {
        return new PaymentRequest(transactionId, sourceBank, null, amount,
                null, null, cardNumber, null, false, "CN");
    }

    public static PaymentRequest crossBorder(TransactionId transactionId, BankId sourceBank,
                                             BankId targetBank, Money amount, String targetBic,
                                             String countryCode) {
        return new PaymentRequest(transactionId, sourceBank, targetBank, amount,
                null, null, null, targetBic, true, countryCode);
    }
}
