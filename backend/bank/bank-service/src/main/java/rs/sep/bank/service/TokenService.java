package rs.sep.bank.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import rs.sep.bank.config.JwtProperties;
import rs.sep.bank.dto.TokenResponseDTO;
import rs.sep.bank.model.BankCustomer;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class TokenService {

    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    public TokenResponseDTO issue(BankCustomer customer) {
        Instant now = clock.instant();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("bank-service")
                .subject(customer.getId().toString())
                .claim("username", customer.getUsername())
                .issuedAt(now)
                .expiresAt(now.plus(jwtProperties.ttl()))
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        return new TokenResponseDTO(token, "Bearer", jwtProperties.ttl().toSeconds());
    }
}