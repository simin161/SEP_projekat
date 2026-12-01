package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.response.PaymentMethodResponse;
import rs.sep.psp.repository.PaymentMethodRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentMethodService {

    private final PaymentMethodRepository paymentMethodRepository;

    @Transactional(readOnly = true)
    public List<PaymentMethodResponse> listAll() {
        return paymentMethodRepository.findAllByOrderByCodeAsc().stream()
                .map(PaymentMethodResponse::from)
                .toList();
    }
}
