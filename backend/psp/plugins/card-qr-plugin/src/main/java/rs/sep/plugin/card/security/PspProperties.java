package rs.sep.plugin.card.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * sep.psp.*
 *
 * @param apiSecret HMAC kljuc deljen sa PSP core-om (poseban od kljuca prema banci);
 *                  u PSP-u sep.plugins.card-qr.api-secret. Prazan = plug-in se ne pokrece.
 */
@ConfigurationProperties(prefix = "sep.psp")
public record PspProperties(String apiSecret) {
}
