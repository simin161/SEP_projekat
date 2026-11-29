package rs.sep.bank.service;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.LoginRequestDTO;
import rs.sep.bank.dto.TokenResponseDTO;
import rs.sep.bank.model.BankCustomer;
import rs.sep.bank.repository.BankCustomerRepository;

import java.util.Optional;

@Service
public class AuthService {

    private final BankCustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final String dummyHash;

    public AuthService(BankCustomerRepository customerRepository, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.dummyHash = passwordEncoder.encode("timing-guard-password");
    }

    @Transactional(readOnly = true)
    public TokenResponseDTO login(LoginRequestDTO request) {
        Optional<BankCustomer> customer = customerRepository.findByUsername(request.username());

        String hash = customer.map(BankCustomer::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = passwordEncoder.matches(request.password(), hash);

        if (customer.isEmpty() || !passwordOk) {
            throw new BadCredentialsException("Invalid username or password");
        }
        return tokenService.issue(customer.get());
    }
}