package rs.sep.plugin.card.model;

/**
 * INITIATED: red upisan, banka jos nije pozvana.
 * PENDING: banka je napravila formu, ceka se kupac i callback.
 * SUCCEEDED / FAILED / EXPIRED: konacan ishod od banke.
 * ERROR: banka nije odgovorila ili je odbila zahtev (status se proverava naknadno).
 */
public enum CardPaymentStatus {
    INITIATED,
    PENDING,
    SUCCEEDED,
    FAILED,
    EXPIRED,
    ERROR;

    public boolean isFinal() {
        return this == SUCCEEDED || this == FAILED || this == EXPIRED;
    }
}
