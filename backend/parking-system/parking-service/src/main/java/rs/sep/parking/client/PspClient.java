package rs.sep.parking.client;

import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;

public interface PspClient {

    /**
     * Step 1 of the payment flow: asks the PSP to start a payment for an order.
     *
     * @throws rs.sep.parking.exceptions.PspUnavailableException the PSP is unreachable, timed out or answered 5xx
     */
    CreatePaymentResponse createPayment(CreatePaymentRequest request);
}
