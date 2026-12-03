package rs.sep.psp.dto.response;

import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.PaymentMethod;

import java.util.List;

public record MerchantMethodResponse(String code, String name, List<String> currencies, boolean active,
                                     String providerMerchantId) {

    public static MerchantMethodResponse of(PaymentMethod method, MerchantMethod settings) {
        return new MerchantMethodResponse(method.getCode(), method.getName(), List.copyOf(method.getCurrencies()),
                settings != null && settings.isActive(), settings == null ? null : settings.getProviderMerchantId());
    }
}
