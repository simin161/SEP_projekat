package rs.sep.plugin.card.bank;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * sep.bank.*
 *
 * @param baseUrl   adresa banke
 * @param apiSecret HMAC kljuc deljen sa bankom (u banci sep.psp.hmac-secret); prazan = plug-in se ne pokrece
 */
@ConfigurationProperties(prefix = "sep.bank")
public record BankProperties(String baseUrl, String apiSecret) {
}
