package com.banking.clearing.routing;

/** 支付清算通道。 */
public enum Channel {
    INTRA_BANK,
    INTERBANK_RTGS,
    INTERBANK_DNS,
    CARD_UNIONPAY,
    CROSS_BORDER_CIPS,
    CROSS_BORDER_SWIFT
}
