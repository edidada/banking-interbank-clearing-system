package com.banking.clearing.routing;

import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.directory.Bank;
import com.banking.clearing.directory.BankDirectory;
import com.banking.clearing.directory.BinEntry;
import com.banking.clearing.directory.BinRegistry;
import com.banking.clearing.directory.SwiftBic;
import com.banking.clearing.directory.SwiftBicDirectory;
import java.util.Optional;

/**
 * 支付路由引擎。
 *
 * <p>路由优先级：卡 BIN → 行内 → 跨境（CIPS/SWIFT）→ 国内大额 RTGS / 小额 DNS。
 * 阈值默认为 100 万元，实际系统应按币种、时段和参与者状态动态配置。</p>
 */
public final class PaymentRoutingEngine {

    public static final Money DEFAULT_RTGS_THRESHOLD = Money.cny("1000000.00");

    private final BankDirectory bankDirectory;
    private final BinRegistry binRegistry;
    private final SwiftBicDirectory swiftBicDirectory;
    private final Money rtgsThreshold;

    public PaymentRoutingEngine(BankDirectory bankDirectory, BinRegistry binRegistry,
                                SwiftBicDirectory swiftBicDirectory) {
        this(bankDirectory, binRegistry, swiftBicDirectory, DEFAULT_RTGS_THRESHOLD);
    }

    public PaymentRoutingEngine(BankDirectory bankDirectory, BinRegistry binRegistry,
                                SwiftBicDirectory swiftBicDirectory, Money rtgsThreshold) {
        this.bankDirectory = bankDirectory;
        this.binRegistry = binRegistry;
        this.swiftBicDirectory = swiftBicDirectory;
        this.rtgsThreshold = rtgsThreshold;
    }

    public RouteDecision route(PaymentRequest request) {
        if (request.cardNumber() != null && !request.cardNumber().isBlank()) {
            BinEntry bin = binRegistry.lookup(request.cardNumber())
                    .orElseThrow(() -> new ValidationException(
                            "unknown card BIN: " + request.cardNumber()));
            bankDirectory.require(bin.issuer());
            return new RouteDecision(Channel.CARD_UNIONPAY, bin.issuer(),
                    "card BIN " + bin.rangeFrom() + " resolved to " + bin.issuer()
                            + " via UnionPay");
        }

        BankId target = request.targetBank();
        if (target == null) {
            throw new ValidationException("target bank is required");
        }
        Bank targetBank = bankDirectory.require(target);

        if (request.sourceBank().equals(target)) {
            return new RouteDecision(Channel.INTRA_BANK, target, "same legal entity");
        }

        if (request.crossBorder()) {
            boolean bicKnown = request.targetBic() != null && !request.targetBic().isBlank()
                    ? SwiftBic.isValid(request.targetBic())
                    : targetBank.swiftBic().isPresent();
            if (!bicKnown) {
                throw new ValidationException("target bank has no usable SWIFT BIC: " + target);
            }
            if (Money.CNY.equals(request.amount().currency())) {
                return new RouteDecision(Channel.CROSS_BORDER_CIPS, target,
                        "CNY cross-border payment via CIPS");
            }
            return new RouteDecision(Channel.CROSS_BORDER_SWIFT, target,
                    request.amount().currency() + " cross-border payment via SWIFT");
        }

        if (!Money.CNY.equals(request.amount().currency())) {
            return new RouteDecision(Channel.CROSS_BORDER_SWIFT, target,
                    "non-CNY payment requires SWIFT messaging");
        }

        if (request.amount().compareTo(rtgsThreshold) >= 0) {
            return new RouteDecision(Channel.INTERBANK_RTGS, target,
                    "amount >= RTGS threshold " + rtgsThreshold);
        }
        return new RouteDecision(Channel.INTERBANK_DNS, target,
                "amount below RTGS threshold " + rtgsThreshold);
    }

    public Optional<BankId> resolveCardIssuer(String cardNumber) {
        return binRegistry.resolveIssuer(cardNumber);
    }

    public Optional<BankId> resolveBic(String bic) {
        return swiftBicDirectory.find(bic);
    }

    public Money rtgsThreshold() {
        return rtgsThreshold;
    }
}
