package rs.sep.psp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.PluginStatusRequest;
import rs.sep.psp.dto.request.RegisterPluginRequest;
import rs.sep.psp.dto.response.PluginResponse;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.service.PluginRegistry;
import rs.sep.psp.service.PluginService;
import rs.sep.psp.util.ClientIpResolver;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/plugins")
@RequiredArgsConstructor
public class AdminPluginController {

    private final PluginService pluginService;
    private final PluginRegistry pluginRegistry;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    List<PluginResponse> list() {
        return pluginService.list();
    }

    @GetMapping("/registry")
    PluginRegistry.RegistryView registry() {
        return pluginRegistry.view();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PluginResponse register(@AuthenticationPrincipal CurrentUser currentUser,
                            @Valid @RequestBody RegisterPluginRequest request, HttpServletRequest httpRequest) {
        return pluginService.register(request, currentUser, clientIpResolver.resolve(httpRequest));
    }

    @PutMapping("/{id}")
    PluginResponse setStatus(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id,
                             @Valid @RequestBody PluginStatusRequest request, HttpServletRequest httpRequest) {
        return pluginService.setStatus(id, request.status(), currentUser, clientIpResolver.resolve(httpRequest));
    }
}
