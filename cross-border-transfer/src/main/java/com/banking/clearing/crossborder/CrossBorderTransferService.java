package com.banking.clearing.crossborder;

import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.routing.Channel;
import com.banking.clearing.routing.PaymentRequest;
import com.banking.clearing.routing.PaymentRoutingEngine;
import com.banking.clearing.routing.RouteDecision;
import java.time.Instant;

/**
 * 跨境支付受理服务：生成 CIPS 或 SWIFT 报文引用。
 *
 * <p>演示系统不连接真实报文网络；该服务验证路由与报文编号生成规则。</p>
 */
public final class CrossBorderTransferService {

    private final PaymentRoutingEngine routingEngine;

    public CrossBorderTransferService(PaymentRoutingEngine routingEngine) {
        this.routingEngine = routingEngine;
    }

    public CrossBorderPaymentReceipt accept(CrossBorderPaymentCommand command) {
        PaymentRequest request = PaymentRequest.crossBorder(command.transactionId(),
                command.sourceBank(), command.targetBank(), command.amount(),
                command.targetBic(), command.countryCode());
        RouteDecision decision = routingEngine.route(request);
        if (decision.channel() != Channel.CROSS_BORDER_CIPS
                && decision.channel() != Channel.CROSS_BORDER_SWIFT) {
            throw new ValidationException("not a cross-border channel: " + decision.channel());
        }
        String prefix = decision.channel() == Channel.CROSS_BORDER_CIPS ? "CIPS" : "SWIFT";
        String messageId = prefix + "-" + command.transactionId().value() + "-" + command.reference();
        return new CrossBorderPaymentReceipt(command.transactionId(), decision.channel(), messageId,
                command.targetBank(), command.amount(), command.reference(), Instant.now());
    }
}
