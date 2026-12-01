package rs.sep.psp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.CreateMerchantRequest;
import rs.sep.psp.dto.request.MerchantStatusRequest;
import rs.sep.psp.dto.response.CreateMerchantResponse;
import rs.sep.psp.dto.response.MerchantResponse;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.service.MerchantService;
import rs.sep.psp.util.ClientIpResolver;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/merchants")
@RequiredArgsConstructor
public class AdminMerchantController {

    private final MerchantService merchantService;
    private final ClientIpResolver clientIpResolver;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CreateMerchantResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                  @Valid @RequestBody CreateMerchantRequest request, HttpServletRequest httpRequest) {
        return merchantService.create(request, currentUser, clientIpResolver.resolve(httpRequest));
    }

    @GetMapping
    List<MerchantResponse> list() {
        return merchantService.list();
    }

    @GetMapping("/{id}")
    MerchantResponse get(@PathVariable UUID id) {
        return merchantService.get(id);
    }

    @PatchMapping("/{id}/status")
    MerchantResponse setStatus(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id,
                               @Valid @RequestBody MerchantStatusRequest request, HttpServletRequest httpRequest) {
        return merchantService.setStatus(id, request.status(), currentUser, clientIpResolver.resolve(httpRequest));
    }
}
