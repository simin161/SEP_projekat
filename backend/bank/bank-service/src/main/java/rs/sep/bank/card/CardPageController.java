package rs.sep.bank.card;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;

import java.util.Optional;

/**
 * Stranica za unos kartice (PAYMENT_URL). Pristup samo sa ispravnim tokenom iz linka.
 * Iznos se uvek cita iz baze; forma ga samo prikazuje i ne salje nazad.
 */
@Controller
@RequestMapping(CardFormHandler.PAGE_PATH)
@RequiredArgsConstructor
public class CardPageController {

    static final String PAYMENT = "payment";

    private final PaymentLinkSigner linkSigner;
    private final CardFormViewService viewService;
    private final CardPaymentService cardPaymentService;

    @GetMapping
    public String show(@PathVariable String paymentId,
                       @RequestParam(name = "t", required = false) String token,
                       Model model, HttpServletResponse response) {
        Optional<CardFormView> view = load(paymentId, token);
        if (view.isEmpty()) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return "card/invalid-link";
        }
        model.addAttribute("form", view.get());
        model.addAttribute("token", token);
        model.addAttribute(PAYMENT, new CardPaymentRequest());
        return "card/payment";
    }

    @PostMapping
    public String pay(@PathVariable String paymentId,
                      @RequestParam(name = "t", required = false) String token,
                      @Valid @ModelAttribute(PAYMENT) CardPaymentRequest request,
                      BindingResult bindingResult,
                      Model model, HttpServletResponse response) {
        Optional<CardFormView> view = load(paymentId, token);
        if (view.isEmpty()) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return "card/invalid-link";
        }
        if (bindingResult.hasErrors()) {
            // Pogresan oblik polja ne trosi pokusaj placanja: forma se prikazuje ponovo.
            request.setSecurityCode(null);
            model.addAttribute("form", view.get());
            model.addAttribute("token", token);
            response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
            return "card/payment";
        }

        PaymentResultDTO result;
        try {
            result = cardPaymentService.pay(paymentId, request);
        } catch (PaymentException ex) {
            result = new PaymentResultDTO(paymentId, null, "FAILED",
                    view.get().amount(), view.get().currency(), ex.getMessage());
        }
        model.addAttribute("form", view.get());
        model.addAttribute("result", result);
        return "card/result";
    }

    private Optional<CardFormView> load(String paymentId, String token) {
        if (!linkSigner.isValid(paymentId, token)) {
            return Optional.empty();
        }
        return viewService.find(paymentId);
    }
}
