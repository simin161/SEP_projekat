package rs.sep.bank.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.PaymentPreviewDTO;
import rs.sep.bank.exception.QrPaymentException;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.qr.IpsQrData;
import rs.sep.bank.qr.IpsQrValidator;
import rs.sep.bank.repository.PaymentFormRepository;
import rs.sep.bank.model.enums.PaymentFormStatus;
import rs.sep.bank.model.enums.PaymentMethod;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class QrPaymentService {

    private static final String REFERENCE_MODEL = "00";
    private final PaymentFormRepository paymentFormRepository;
    private final Clock clock;
    private final IpsQrValidator ipsQrValidator = new IpsQrValidator();

    @Transactional(readOnly = true)
    public PaymentPreviewDTO check(String qrText) {
        IpsQrData data = parseQr(qrText);
        String paymentId = extractPaymentId(data.reference());
        PaymentForm form = paymentFormRepository.findById(paymentId)
                .orElseThrow(() -> new QrPaymentException("Payment not found"));
        validateForm(form, data);

        return new PaymentPreviewDTO(
                form.getPaymentId(),
                form.getMerchant().getName(),
                form.getMerchant().getAccount().getAccountNumber(),
                form.getAmount(),
                form.getCurrency(),
                data.purpose()
        );
    }

    private IpsQrData parseQr(String qrText) {
        try {
            return ipsQrValidator.validate(qrText);
        } catch (IllegalArgumentException e) {
            throw new QrPaymentException("Invalid QR code: " + e.getMessage());
        }
    }

    private String extractPaymentId(String reference) {
        if (reference == null || !reference.startsWith(REFERENCE_MODEL)
                || reference.length() == REFERENCE_MODEL.length()) {
            throw new QrPaymentException("QR code is not a payment of this bank");
        }
        return reference.substring(REFERENCE_MODEL.length());
    }

    private void validateForm(PaymentForm form, IpsQrData data) {
        if (form.getMethod() != PaymentMethod.IPS_QR) {
            throw new QrPaymentException("Payment is not an IPS QR payment");
        }
        if (form.getStatus() != PaymentFormStatus.NEW) {
            throw new QrPaymentException("Payment is already completed or expired");
        }
        if (!form.getExpiresAt().isAfter(clock.instant())) {
            throw new QrPaymentException("Payment has expired");
        }
        if (form.getAmount().compareTo(data.amount()) != 0) {
            throw new QrPaymentException("QR amount does not match the payment");
        }
        String merchantAccount = form.getMerchant().getAccount().getAccountNumber();
        if (!merchantAccount.equals(data.recipientAccount())) {
            throw new QrPaymentException("QR account does not match the payment");
        }
    }
}
