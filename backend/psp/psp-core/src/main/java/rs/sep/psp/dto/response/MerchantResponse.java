package rs.sep.psp.dto.response;

import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.enums.MerchantStatus;

import java.time.Instant;
import java.util.UUID;

public record MerchantResponse(UUID id, String merchantId, String name, MerchantStatus status, String webhookUrl,
                               String successUrl, String failedUrl, String errorUrl, int rateLimitPerMin,
                               Instant createdAt) {

    public static MerchantResponse from(Merchant merchant) {
        return new MerchantResponse(merchant.getId(), merchant.getMerchantId(), merchant.getName(),
                merchant.getStatus(), merchant.getWebhookUrl(), merchant.getSuccessUrl(), merchant.getFailedUrl(),
                merchant.getErrorUrl(), merchant.getRateLimitPerMin(), merchant.getCreatedAt());
    }
}
