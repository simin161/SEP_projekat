package rs.sep.plugin.card.bank;

import rs.sep.plugin.card.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;

/** Plug-in -> banka, korak 3: POST /api/psp/payment-forms (tabela 2 iz specifikacije). */
public record BankCreateFormRequest(
        String merchantId,
        BigDecimal amount,
        String currency,
        long stan,
        Instant pspTimestamp,
        PaymentMethod method
) {
}
