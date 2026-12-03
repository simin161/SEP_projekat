package rs.sep.psp.dto.response;

public record CreateMerchantResponse(MerchantResponse merchant, String apiSecret, String adminEmail,
                                     String temporaryPassword) {
}
