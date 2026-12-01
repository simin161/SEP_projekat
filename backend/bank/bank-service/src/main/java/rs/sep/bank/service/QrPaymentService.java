package rs.sep.bank.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.PaymentPreviewDTO;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.qr.IpsQrData;
import rs.sep.bank.qr.IpsQrValidator;
import rs.sep.bank.repository.BankAccountRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QrPaymentService {

    private static final String REFERENCE_MODEL = "00";
    private final PaymentFormRepository paymentFormRepository;
    private final BankAccountRepository bankAccountRepository;
    private final IpsQrValidator ipsQrValidator = new IpsQrValidator();
    private final PaymentProcessingService paymentProcessingService;

    @Transactional(readOnly = true)
    public PaymentPreviewDTO check(String qrText) {
        IpsQrData data = parseQr(qrText);
        String paymentId = extractPaymentId(data.reference());
        PaymentForm form = paymentFormRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentException("Payment not found"));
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

    @Transactional
    public PaymentResultDTO pay(String qrText, UUID customerId) {
        IpsQrData data = parseQr(qrText);
        String paymentId = extractPaymentId(data.reference());
        PaymentForm form = paymentFormRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentException("Payment not found"));
        validateForm(form, data);

        BankAccount account = bankAccountRepository
                .findFirstByCustomerIdAndCurrency(customerId, form.getCurrency())
                .orElseThrow(() -> new PaymentException("You have no account in " + form.getCurrency()));

        return paymentProcessingService.complete(form, account, null);
    }

    private IpsQrData parseQr(String qrText) {
        try {
            return ipsQrValidator.validate(qrText);
        } catch (IllegalArgumentException e) {
            throw new PaymentException("Invalid QR code: " + e.getMessage());
        }
    }

    private String extractPaymentId(String reference) {
        if (reference == null || !reference.startsWith(REFERENCE_MODEL)
                || reference.length() == REFERENCE_MODEL.length()) {
            throw new PaymentException("QR code is not a payment of this bank");
        }
        return reference.substring(REFERENCE_MODEL.length());
    }

    private void validateForm(PaymentForm form, IpsQrData data) {
        paymentProcessingService.checkForm(form, PaymentMethod.IPS_QR);
        if (form.getAmount().compareTo(data.amount()) != 0) {
            throw new PaymentException("QR amount does not match the payment");
        }
        String merchantAccount = form.getMerchant().getAccount().getAccountNumber();
        if (!merchantAccount.equals(data.recipientAccount())) {
            throw new PaymentException("QR account does not match the payment");
        }
    }
}
