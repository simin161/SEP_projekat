package rs.sep.psp.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.response.PaymentMethodResponse;
import rs.sep.psp.service.PaymentMethodService;

import java.util.List;

@RestController
@RequestMapping("/api/admin/payment-methods")
@RequiredArgsConstructor
public class AdminPaymentMethodController {

    private final PaymentMethodService paymentMethodService;

    @GetMapping
    List<PaymentMethodResponse> list() {
        return paymentMethodService.listAll();
    }
}
