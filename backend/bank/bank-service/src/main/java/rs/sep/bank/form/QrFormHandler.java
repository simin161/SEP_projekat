package rs.sep.bank.form;

import org.springframework.stereotype.Component;
import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.qr.IpsQrData;
import rs.sep.bank.qr.IpsQrGenerator;
import rs.sep.bank.qr.IpsQrImageGenerator;

import java.util.Base64;

@Component
public class QrFormHandler implements PaymentFormHandler {

    private static final String REFERENCE_MODEL = "00";
    private static final String PAYMENT_CODE = "221";
    private static final String PURPOSE = "Parkiranje";
    private static final int IMAGE_SIZE = 300;

    private final IpsQrGenerator generator = new IpsQrGenerator();
    private final IpsQrImageGenerator imageGenerator = new IpsQrImageGenerator();

    @Override
    public PaymentMethod method() {
        return PaymentMethod.IPS_QR;
    }

    @Override
    public PaymentFormResponseDTO buildResponse(PaymentForm form) {
        IpsQrData data = new IpsQrData(
                form.getMerchant().getAccount().getAccountNumber(),
                form.getMerchant().getName(),
                form.getAmount(),
                PAYMENT_CODE,
                PURPOSE,
                REFERENCE_MODEL + form.getPaymentId()
        );

        String qrText = generator.generate(data);
        String qrImage = Base64.getEncoder().encodeToString(imageGenerator.generatePng(qrText, IMAGE_SIZE));
        form.setQrPayload(qrText);

        return new PaymentFormResponseDTO(
                form.getPaymentId(), PaymentMethod.IPS_QR, form.getExpiresAt(), qrText, qrImage, null);
    }
}