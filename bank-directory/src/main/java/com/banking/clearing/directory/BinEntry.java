package com.banking.clearing.directory;

import com.banking.clearing.common.id.BankId;
import java.util.Locale;
import java.util.Objects;

/**
 * 卡 BIN 区间条目，对应卡号前 6 到 8 位。
 *
 * @param rangeFrom 起始卡号前缀，6-8 位数字
 * @param rangeTo   结束卡号前缀，与 rangeFrom 等长
 * @param issuer    发卡机构
 * @param cardType  卡类型
 * @param country   国家或地区代码，例如 CN
 */
public record BinEntry(String rangeFrom, String rangeTo, BankId issuer, CardType cardType, String country) {

    public BinEntry {
        Objects.requireNonNull(rangeFrom, "rangeFrom");
        Objects.requireNonNull(rangeTo, "rangeTo");
        Objects.requireNonNull(issuer, "issuer");
        Objects.requireNonNull(cardType, "cardType");
        if (!rangeFrom.matches("\\d{6,8}") || !rangeTo.matches("\\d{6,8}")) {
            throw new IllegalArgumentException("BIN ranges must be 6-8 digits");
        }
        if (rangeFrom.length() != rangeTo.length()) {
            throw new IllegalArgumentException("BIN range boundaries must have equal length");
        }
        if (rangeFrom.compareTo(rangeTo) > 0) {
            throw new IllegalArgumentException("BIN rangeFrom must not exceed rangeTo");
        }
        if (country == null || country.isBlank()) {
            throw new IllegalArgumentException("country must not be blank");
        }
        country = country.toUpperCase(Locale.ROOT);
    }

    public static BinEntry exact(String prefix, BankId issuer, CardType cardType) {
        return new BinEntry(prefix, prefix, issuer, cardType, "CN");
    }

    public int rangeLength() {
        return rangeFrom.length();
    }

    public boolean matches(String cardNumber) {
        String digits = cardNumber == null ? "" : cardNumber.replaceAll("\\s+", "");
        if (!digits.matches("\\d{6,19}") || digits.length() < rangeLength()) {
            return false;
        }
        String prefix = digits.substring(0, rangeLength());
        return prefix.compareTo(rangeFrom) >= 0 && prefix.compareTo(rangeTo) <= 0;
    }
}
