package com.banking.clearing.directory;

import java.util.Locale;

/**
 * SWIFT BIC：8 位或 11 位。
 *
 * <p>结构：4 位银行代码 + 2 位国家代码 + 2 位位置代码 + 可选 3 位分行代码。</p>
 */
public record SwiftBic(String value) {

    private static final String PATTERN = "[A-Z]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?";

    public SwiftBic {
        if (!isValid(value)) {
            throw new IllegalArgumentException("invalid SWIFT BIC: " + value);
        }
        value = value.toUpperCase(Locale.ROOT);
    }

    public static boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        String candidate = value.trim().toUpperCase(Locale.ROOT);
        return (candidate.length() == 8 || candidate.length() == 11) && candidate.matches(PATTERN);
    }

    public String bankCode() {
        return value.substring(0, 4);
    }

    public String countryCode() {
        return value.substring(4, 6);
    }

    public String locationCode() {
        return value.substring(6, 8);
    }

    public String branchCode() {
        return value.length() == 11 ? value.substring(8) : "XXX";
    }

    @Override
    public String toString() {
        return value;
    }
}
