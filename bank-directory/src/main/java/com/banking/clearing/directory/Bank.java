package com.banking.clearing.directory;

import com.banking.clearing.common.id.BankId;
import java.util.Locale;
import java.util.Optional;

/**
 * 银行法人机构。
 *
 * @param id            机构标识，例如 ICBC
 * @param name          中文全称
 * @param shortName     中文简称
 * @param cnapsCategory CNAPS 银行类别代码，例如 102
 * @param bic           SWIFT BIC，可为空
 */
public record Bank(BankId id, String name, String shortName, String cnapsCategory, String bic) {

    public Bank {
        if (id == null) {
            throw new IllegalArgumentException("bank id must not be null");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("bank name must not be blank");
        }
        if (shortName == null || shortName.isBlank()) {
            throw new IllegalArgumentException("bank short name must not be blank");
        }
        if (cnapsCategory == null || !cnapsCategory.matches("\\d{3}")) {
            throw new IllegalArgumentException("CNAPS category must be 3 digits: " + cnapsCategory);
        }
        if (bic != null) {
            bic = bic.toUpperCase(Locale.ROOT);
            if (!SwiftBic.isValid(bic)) {
                throw new IllegalArgumentException("invalid SWIFT BIC: " + bic);
            }
        }
    }

    public Optional<SwiftBic> swiftBic() {
        return Optional.ofNullable(bic).map(SwiftBic::new);
    }
}
