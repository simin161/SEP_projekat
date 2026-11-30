package rs.sep.bank.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.bank.dto.AccountDTO;
import rs.sep.bank.repository.BankAccountRepository;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/mobile")
@RequiredArgsConstructor
public class CustomerController {

    private final BankAccountRepository bankAccountRepository;

    @GetMapping("/me")
    public Map<String, String> me(@AuthenticationPrincipal Jwt jwt) {
        return Map.of(
                "id", jwt.getSubject(),
                "username", jwt.getClaimAsString("username")
        );
    }

    @GetMapping("/account")
    public ResponseEntity<AccountDTO> account(@AuthenticationPrincipal Jwt jwt) {
        UUID customerId = UUID.fromString(jwt.getSubject());
        return bankAccountRepository.findFirstByCustomerIdAndCurrency(customerId, "RSD")
                .map(a -> ResponseEntity.ok(new AccountDTO(
                        a.getAccountNumber(), a.getAvailable(), a.getReserved(), a.getCurrency())))
                .orElse(ResponseEntity.notFound().build());
    }
}