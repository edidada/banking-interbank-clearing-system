package com.banking.clearing.directory;

/**
 * 12 位 CNAPS 联行号。
 *
 * <p>结构：3 位银行类别 + 4 位地区代码 + 4 位分支机构代码 + 1 位校验位。
 * 本项目按教学目的校验结构，不实现央行真实校验位算法。</p>
 */
public record CnapsCode(String value) {

    public CnapsCode {
        if (!isStructurallyValid(value)) {
            throw new IllegalArgumentException("invalid CNAPS code: " + value);
        }
    }

    public static boolean isStructurallyValid(String value) {
        return value != null && value.matches("\\d{12}");
    }

    public String bankCategory() {
        return value.substring(0, 3);
    }

    public String regionCode() {
        return value.substring(3, 7);
    }

    public String branchCode() {
        return value.substring(7, 11);
    }

    public String checkDigit() {
        return value.substring(11);
    }

    @Override
    public String toString() {
        return value;
    }
}
