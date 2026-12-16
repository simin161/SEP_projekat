package rs.sep.parking.client;

import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;
import rs.sep.parking.dto.psp.PaymentStatusResponse;
import rs.sep.parking.dto.psp.RefundRequest;
import rs.sep.parking.dto.psp.RefundResponse;

import java.util.Optional;

public interface PspClient {

    /**
     * Step 1 of the payment flow: asks the PSP to start a payment for an order.
     *
     * @throws rs.sep.parking.exceptions.PspUnavailableException the PSP is unreachable, timed out or answered 5xx
     */
    CreatePaymentResponse createPayment(CreatePaymentRequest request);

    /**
     * Asks the PSP for the current status of the payment of an order; empty if the PSP has no such payment.
     *
     * @throws rs.sep.parking.exceptions.PspUnavailableException the PSP is unreachable, timed out or answered 5xx
     */
    Optional<PaymentStatusResponse> findPayment(String merchantOrderId);

    /**
     * Refundacija: trazi od PSP-a da kupcu vrati novac za placanje porudzbine. Idempotentno: ponovljen
     * zahtev za isto placanje vraca istu refundaciju.
     *
     * @throws rs.sep.parking.exceptions.PspUnavailableException  PSP (ili plug-in/banka iza njega) ne odgovara
     * @throws rs.sep.parking.exceptions.PspRefundRejectedException PSP kaze da nema sta da se vrati (404/409)
     */
    RefundResponse refund(RefundRequest request);
}
