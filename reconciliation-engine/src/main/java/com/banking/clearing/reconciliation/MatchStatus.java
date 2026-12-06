package com.banking.clearing.reconciliation;

/** 对账差异类型。 */
public enum MatchStatus {
    MATCHED,
    MISSING_EXTERNAL,
    MISSING_INTERNAL,
    AMOUNT_MISMATCH
}
