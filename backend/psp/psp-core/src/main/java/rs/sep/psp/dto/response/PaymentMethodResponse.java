package rs.sep.psp.dto.response;

import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.enums.PluginStatus;

import java.util.List;
import java.util.UUID;

public record PaymentMethodResponse(UUID id, String code, String name, List<String> currencies, boolean active,
                                    String pluginCode, PluginStatus pluginStatus) {

    public static PaymentMethodResponse from(PaymentMethod method) {
        return new PaymentMethodResponse(method.getId(), method.getCode(), method.getName(),
                List.copyOf(method.getCurrencies()), method.isActive(), method.getPlugin().getCode(),
                method.getPlugin().getStatus());
    }
}
