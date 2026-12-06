package com.banking.clearing.routing;

import com.banking.clearing.common.id.BankId;

/** 路由决策结果。 */
public record RouteDecision(Channel channel, BankId targetBank, String reason) {

    public RouteDecision {
        if (channel == null || targetBank == null) {
            throw new IllegalArgumentException("channel and target bank are required");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("routing reason must not be blank");
        }
    }
}
