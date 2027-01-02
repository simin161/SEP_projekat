package rs.sep.plugin.crypto.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.dto.RefundRequest;
import rs.sep.plugin.crypto.dto.RefundResponse;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;

@Service
@RequiredArgsConstructor
public class RefundService {

    private final CryptoPaymentRepository payments;
    private final RefundSender sender;

    public RefundResponse refund(RefundRequest request) {
        CryptoPayment payment = payments.findById(request.attemptId()).orElseThrow(RefundException.NotFound::new);
        if (payment.getStatus() != CryptoPaymentStatus.CONFIRMED) {
            throw new RefundException.NotRefundable("Attempt was not charged");
        }

        CryptoRefund refund = send(payment.getTxHash(), request);
        return switch (refund.getStatus()) {
            case SENT -> toResponse(request, payment, refund, "PENDING");
            case CONFIRMED -> toResponse(request, payment, refund, "SUCCEEDED");
            case FAILED -> throw new RefundException.NotRefundable("Refund transaction failed");
        };
    }

    private CryptoRefund send(String depositTxHash, RefundRequest request) {
        try {
            return sender.send(depositTxHash, request.refundId());
        } catch (ChainUnavailableException e) {
            throw new RefundException.Unavailable("Crypto network is not available", e);
        }
    }

    private static RefundResponse toResponse(RefundRequest request, CryptoPayment payment, CryptoRefund refund,
                                             String status) {
        return new RefundResponse(request.refundId(), payment.getAttemptId(), status, payment.getAmount(),
                payment.getCurrency(), refund.getRefundTxHash(), refund.getConfirmedAt());
    }
}
