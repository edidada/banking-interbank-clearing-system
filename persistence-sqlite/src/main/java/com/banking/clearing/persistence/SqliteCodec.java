package com.banking.clearing.persistence;

import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 数据库文本与领域值之间的转换。 */
final class SqliteCodec {

    private SqliteCodec() {
    }

    static String amount(Money money) {
        return money.amount().toPlainString();
    }

    static Money money(String amount, String currency) {
        return Money.of(new BigDecimal(amount), currency);
    }

    static String instant(Instant value) {
        return value.toString();
    }

    static Instant instant(String value) {
        return Instant.parse(value);
    }

    static String date(LocalDate value) {
        return value == null ? null : value.toString();
    }

    static LocalDate date(String value) {
        return value == null ? null : LocalDate.parse(value);
    }
}