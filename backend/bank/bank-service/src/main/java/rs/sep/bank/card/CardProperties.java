package rs.sep.bank.card;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Podesavanja kartičnog placanja (sep.card.*).
 *
 * @param publicUrl  javna adresa banke koju vidi pregledac kupca (ide u PAYMENT_URL)
 * @param linkSecret HMAC kljuc za token u PAYMENT_URL-u (bar 32 bajta)
 * @param keys       kljucevi za podatke kartice; koristi ih CardCrypto
 * @param demoCards  da li se pri pokretanju ubacuju demo kartice (samo lokalno)
 */
@ConfigurationProperties(prefix = "sep.card")
public record CardProperties(String publicUrl, String linkSecret, Keys keys, boolean demoCards) {

    /**
     * Base64 kljucevi, svaki 32 bajta.
     *
     * @param panEncryption AES-GCM kljuc za pan_enc
     * @param panHash       HMAC kljuc za pan_hash (pretraga kartice po PAN-u)
     * @param cvv           HMAC kljuc iz kog se racuna CVV (CVV se nikad ne cuva)
     */
    public record Keys(String panEncryption, String panHash, String cvv) {
    }
}
