package rs.sep.psp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.MerchantSettingsRequest;
import rs.sep.psp.dto.request.SetMethodActiveRequest;
import rs.sep.psp.dto.response.ApiKeyResponse;
import rs.sep.psp.dto.response.MerchantMethodResponse;
import rs.sep.psp.dto.response.MerchantResponse;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.service.MerchantMethodService;
import rs.sep.psp.service.MerchantService;
import rs.sep.psp.util.ClientIpResolver;

import java.util.List;

@RestController
@RequestMapping("/api/merchant")
@RequiredArgsConstructor
public class MerchantController {

    private final MerchantService merchantService;
    private final MerchantMethodService merchantMethodService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping("/profile")
    MerchantResponse profile(@AuthenticationPrincipal CurrentUser currentUser) {
        return merchantService.profile(currentUser.merchantId());
    }

    @PutMapping("/settings")
    MerchantResponse updateSettings(@AuthenticationPrincipal CurrentUser currentUser,
                                    @Valid @RequestBody MerchantSettingsRequest request,
                                    HttpServletRequest httpRequest) {
        return merchantService.updateSettings(currentUser.merchantId(), request, currentUser,
                clientIpResolver.resolve(httpRequest));
    }

    @GetMapping("/methods")
    List<MerchantMethodResponse> methods(@AuthenticationPrincipal CurrentUser currentUser) {
        return merchantMethodService.listOwn(currentUser.merchantId());
    }

    @PutMapping("/methods/{code}")
    MerchantMethodResponse setMethodActive(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable String code,
                                           @Valid @RequestBody SetMethodActiveRequest request,
                                           HttpServletRequest httpRequest) {
        return merchantMethodService.setActive(currentUser.merchantId(), code, request.active(), currentUser,
                clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/api-key/rotate")
    ApiKeyResponse rotateApiKey(@AuthenticationPrincipal CurrentUser currentUser, HttpServletRequest httpRequest) {
        return merchantService.rotateApiKey(currentUser.merchantId(), currentUser,
                clientIpResolver.resolve(httpRequest));
    }
}
