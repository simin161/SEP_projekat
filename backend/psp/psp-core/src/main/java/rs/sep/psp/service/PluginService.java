package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.psp.client.PluginCapabilities;
import rs.sep.psp.client.PluginCapabilitiesClient;
import rs.sep.psp.dto.request.RegisterPluginRequest;
import rs.sep.psp.dto.response.PluginResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.repository.PluginRepository;
import rs.sep.psp.security.CurrentUser;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PluginService {

    private static final String ENTITY = "plugin";
    private static final Pattern METHOD_CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,63}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final int MAX_VERSION_LENGTH = 64;

    private final PluginRepository pluginRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PluginCapabilitiesClient capabilitiesClient;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final TransactionTemplate transactionTemplate;

    public PluginResponse register(RegisterPluginRequest request, CurrentUser actor, String sourceIp) {
        String code = request.code();
        if (pluginRepository.existsByCode(code)) {
            throw new ConflictException("plugin.codeTaken", "A plug-in with this code is already registered");
        }

        PluginCapabilities capabilities;
        try {
            capabilities = validated(capabilitiesClient.fetch(request.baseUrl()));
            for (String method : capabilities.methods()) {
                if (paymentMethodRepository.findByCode(method).isPresent()) {
                    throw new ConflictException("method.codeTaken",
                            "Payment method " + method + " is already provided by another plug-in");
                }
            }
        } catch (ValidationException | ConflictException e) {
            auditService.log(actor.userId(), ActorType.USER, AuditAction.PLUGIN_REGISTRATION_FAILED, ENTITY, null,
                    AuditResult.FAILURE, sourceIp, Map.of("code", code, "reason", e.getCode()));
            throw e;
        }

        PluginResponse response = transactionTemplate.execute(status -> {
            Plugin plugin = pluginRepository.saveAndFlush(Plugin.builder()
                    .code(code)
                    .baseUrl(request.baseUrl())
                    .mtlsCertFingerprint(normalizeFingerprint(request.certFingerprint()))
                    .version(capabilities.version())
                    .build());
            for (String method : capabilities.methods()) {
                paymentMethodRepository.save(PaymentMethod.builder()
                        .code(method)
                        .name(method)
                        .plugin(plugin)
                        .currencies(List.copyOf(capabilities.currencies()))
                        .build());
            }
            outboxService.registryEvent(OutboxService.PLUGIN_REGISTERED, plugin);
            return PluginResponse.of(plugin, capabilities.methods());
        });

        auditService.log(actor.userId(), ActorType.USER, AuditAction.PLUGIN_REGISTERED, ENTITY,
                response.id().toString(), AuditResult.SUCCESS, sourceIp,
                Map.of("code", code, "methods", capabilities.methods(), "version", capabilities.version()));
        return response;
    }

    @Transactional(readOnly = true)
    public List<PluginResponse> list() {
        Map<UUID, List<String>> methodsByPlugin = paymentMethodRepository.findAllByOrderByCodeAsc().stream()
                .collect(Collectors.groupingBy(method -> method.getPlugin().getId(),
                        Collectors.mapping(PaymentMethod::getCode, Collectors.toList())));
        return pluginRepository.findAllByOrderByCodeAsc().stream()
                .map(plugin -> PluginResponse.of(plugin, methodsByPlugin.getOrDefault(plugin.getId(), List.of())))
                .toList();
    }

    @Transactional
    public PluginResponse setStatus(UUID id, PluginStatus status, CurrentUser actor, String sourceIp) {
        Plugin plugin = pluginRepository.findById(id).orElseThrow(() -> new NotFoundException(ENTITY));
        PluginStatus previous = plugin.getStatus();
        if (previous != status) {
            plugin.setStatus(status);
            outboxService.registryEvent(status == PluginStatus.DISABLED ? OutboxService.PLUGIN_DISABLED
                    : OutboxService.PLUGIN_ENABLED, plugin);
            auditService.log(actor.userId(), ActorType.USER, AuditAction.PLUGIN_STATUS_CHANGED, ENTITY, id.toString(),
                    AuditResult.SUCCESS, sourceIp, Map.of("code", plugin.getCode(), "from", previous.name(),
                            "to", status.name()));
        }
        List<String> methods = paymentMethodRepository.findAllByPlugin_Id(id).stream()
                .map(PaymentMethod::getCode)
                .sorted()
                .toList();
        return PluginResponse.of(plugin, methods);
    }

    private static PluginCapabilities validated(PluginCapabilities capabilities) {
        boolean valid = capabilities.methods() != null && !capabilities.methods().isEmpty()
                && capabilities.methods().stream().allMatch(m -> m != null && METHOD_CODE.matcher(m).matches())
                && capabilities.methods().stream().distinct().count() == capabilities.methods().size()
                && capabilities.currencies() != null && !capabilities.currencies().isEmpty()
                && capabilities.currencies().stream().allMatch(c -> c != null && CURRENCY.matcher(c).matches())
                && capabilities.version() != null && !capabilities.version().isBlank()
                && capabilities.version().length() <= MAX_VERSION_LENGTH;
        if (!valid) {
            throw new ValidationException("plugin.invalidContract", "The plug-in's /capabilities answer is not valid");
        }
        return capabilities;
    }

    private static String normalizeFingerprint(String fingerprint) {
        return fingerprint == null || fingerprint.isBlank() ? null
                : fingerprint.replace(":", "").toUpperCase(Locale.ROOT);
    }
}
