package rs.sep.bank.form;

import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;

public interface PaymentFormHandler {

    PaymentMethod method();

    PaymentFormResponseDTO buildResponse(PaymentForm form);
}