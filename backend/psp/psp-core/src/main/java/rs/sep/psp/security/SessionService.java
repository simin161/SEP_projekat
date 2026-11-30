package rs.sep.psp.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import rs.sep.psp.config.SecurityProperties;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.util.TokenGenerator;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SessionService {

    private static final String KEY_PREFIX = "psp:session:";
    private static final String USER_ID = "userId";
    private static final String ROLE = "role";
    private static final String MERCHANT_ID = "merchantId";
    private static final String SCOPE = "scope";

    private final StringRedisTemplate redis;
    private final TokenGenerator tokenGenerator;
    private final Duration ttl;

    public SessionService(StringRedisTemplate redis, TokenGenerator tokenGenerator, SecurityProperties properties) {
        this.redis = redis;
        this.tokenGenerator = tokenGenerator;
        this.ttl = properties.sessionTtl();
    }

    public String create(SessionData session) {
        String token = tokenGenerator.sessionToken();
        String key = keyFor(token);
        Map<String, String> fields = new HashMap<>();
        fields.put(USER_ID, session.userId().toString());
        fields.put(ROLE, session.role().name());
        fields.put(SCOPE, session.scope().name());
        if (session.merchantId() != null) {
            fields.put(MERCHANT_ID, session.merchantId().toString());
        }
        redis.opsForHash().putAll(key, fields);
        redis.expire(key, ttl);
        return token;
    }

    public Optional<CurrentUser> find(String token) {
        String key = keyFor(token);
        Map<Object, Object> fields = redis.opsForHash().entries(key);
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        redis.expire(key, ttl);
        Object merchantId = fields.get(MERCHANT_ID);
        return Optional.of(new CurrentUser(
                UUID.fromString((String) fields.get(USER_ID)),
                Role.valueOf((String) fields.get(ROLE)),
                merchantId == null ? null : UUID.fromString((String) merchantId),
                SessionScope.valueOf((String) fields.get(SCOPE)),
                key));
    }

    public void delete(String sessionKey) {
        redis.delete(sessionKey);
    }

    private static String keyFor(String token) {
        return KEY_PREFIX + sha256(token);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
