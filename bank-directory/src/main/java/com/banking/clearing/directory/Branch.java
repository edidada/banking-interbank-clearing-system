package com.banking.clearing.directory;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;

/**
 * 银行分支机构。
 *
 * @param id   支行标识
 * @param bank 所属法人银行
 * @param name 支行名称
 * @param cnaps CNAPS 联行号
 * @param bic   SWIFT BIC，可为空
 */
public record Branch(BranchId id, BankId bank, String name, CnapsCode cnaps, SwiftBic bic) {

    public Branch {
        if (id == null || bank == null || cnaps == null) {
            throw new IllegalArgumentException("branch id, bank and CNAPS code are required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("branch name must not be blank");
        }
    }
}
