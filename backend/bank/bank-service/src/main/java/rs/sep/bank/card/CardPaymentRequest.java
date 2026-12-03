package rs.sep.bank.card;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Podaci sa forme za unos kartice. Ovde je samo provera oblika polja;
 * Lunova formula, opseg meseca, istek kartice i CVV se proveravaju u CardPaymentService.
 * Klasa (ne record) jer je Thymeleaf vezuje preko getter-a i setter-a.
 */
@Getter
@Setter
@NoArgsConstructor
public class CardPaymentRequest {

    @NotBlank
    @Size(max = 100)
    private String holderName;

    /** PAN sa ili bez razmaka; 12-19 cifara. */
    @NotBlank
    @Pattern(regexp = "^[0-9 ]{12,23}$", message = "Card number must contain 12 to 19 digits")
    private String pan;

    /** Datum isteka u obliku MM/YY. */
    @NotBlank
    @Pattern(regexp = "^\\d{2}/\\d{2}$", message = "Use the MM/YY format")
    private String expiry;

    @NotBlank
    @Pattern(regexp = "^\\d{3,4}$", message = "Security code has 3 or 4 digits")
    private String securityCode;

    /** PAN bez razmaka. */
    public String digitsOnlyPan() {
        return pan == null ? null : pan.replace(" ", "");
    }

    /** PAN i CVV nikad ne smeju u log (PCI DSS 3.3 i 3.4). */
    @Override
    public String toString() {
        String digits = digitsOnlyPan();
        String last4 = digits != null && digits.length() >= 4 ? digits.substring(digits.length() - 4) : "????";
        return "CardPaymentRequest[pan=****" + last4 + ", expiry=" + expiry + ", securityCode=***]";
    }
}
