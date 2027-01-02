package rs.sep.plugin.crypto.service;

import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;

import java.time.Instant;

final class DepositRules {

    enum Decision {
        ACCEPT,
        UNDERPAID,
        RETURN,
        IGNORE
    }

    private DepositRules() {
    }

    static Decision decide(CryptoPayment payment, CryptoDeposit deposit, boolean succeeded, Instant now) {
        if (!succeeded) {
            return Decision.IGNORE;
        }
        if (payment.getStatus() != CryptoPaymentStatus.AWAITING) {
            return Decision.RETURN;
        }
        if (deposit.getBlockTime().isAfter(payment.getExpiresAt()) || now.isAfter(payment.getSettleBy())) {
            return Decision.RETURN;
        }
        if (deposit.getWei().compareTo(payment.getExpectedWei()) < 0) {
            return Decision.UNDERPAID;
        }
        return Decision.ACCEPT;
    }
}
