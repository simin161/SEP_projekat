package rs.sep.bank.card;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CardFormViewServiceTest {

    @Test
    void onlyHttpReturnUrlsBecomeLinks() {
        assertThat(CardFormViewService.safeReturnUrl("https://localhost:5173/checkout/abc?x=1"))
                .isEqualTo("https://localhost:5173/checkout/abc?x=1");
        assertThat(CardFormViewService.safeReturnUrl("http://psp.local/checkout")).isEqualTo("http://psp.local/checkout");

        assertThat(CardFormViewService.safeReturnUrl(null)).isNull();
        assertThat(CardFormViewService.safeReturnUrl(" ")).isNull();
        assertThat(CardFormViewService.safeReturnUrl("javascript:alert(1)")).isNull();
        assertThat(CardFormViewService.safeReturnUrl("data:text/html,hi")).isNull();
        assertThat(CardFormViewService.safeReturnUrl("/checkout/abc")).isNull();
        assertThat(CardFormViewService.safeReturnUrl("https://bad host/")).isNull();
    }
}
