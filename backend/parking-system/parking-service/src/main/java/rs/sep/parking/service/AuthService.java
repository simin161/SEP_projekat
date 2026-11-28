package rs.sep.parking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.parking.dto.auth.LoginRequest;
import rs.sep.parking.dto.auth.TokenResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.dto.auth.RegisterRequest;
import rs.sep.parking.dto.auth.UserResponse;
import rs.sep.parking.model.AppUser;
import rs.sep.parking.model.enums.UserRole;
import rs.sep.parking.repositories.AppUserRepository;

import java.util.Optional;

import static rs.sep.parking.common.constants.ErrorMessages.EMAIL_TAKEN;
import static rs.sep.parking.common.constants.ErrorMessages.INVALID_CREDENTIALS;

@Service
@RequiredArgsConstructor
public class AuthService {

    static final String TIMING_GUARD_HASH = "$2a$12$n/vkRxNRqH1YkTsETTuTlOQBdfgm94pvjx4qKtbzxlie.XzjfdJUy";

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new DuplicateFoundException(EMAIL_TAKEN);
        }
        AppUser user = AppUser.builder()
                .email(request.email())
                .fullName(request.fullName())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(UserRole.DRIVER)
                .build();
        try {
            // Two concurrent requests can both pass the check above; the unique index decides.
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateFoundException(EMAIL_TAKEN);
        }
        return UserResponse.from(user);
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Optional<AppUser> user = userRepository.findByEmailIgnoreCase(request.email());
        String hash = user.map(AppUser::getPasswordHash).orElse(TIMING_GUARD_HASH);

        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);

        if (user.isEmpty() || !passwordMatches) {
            throw new BadCredentialsException(INVALID_CREDENTIALS);
        }

        return tokenService.issue(user.get());
    }
}
