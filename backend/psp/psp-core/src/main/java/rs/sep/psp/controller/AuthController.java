package rs.sep.psp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.ChangePasswordRequest;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.request.MfaCodeRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.dto.response.MeResponse;
import rs.sep.psp.dto.response.MfaSetupResponse;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.service.AuthService;
import rs.sep.psp.util.ClientIpResolver;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final ClientIpResolver clientIpResolver;

    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return authService.login(request, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/login/mfa")
    LoginResponse loginMfa(@AuthenticationPrincipal CurrentUser currentUser,
                           @Valid @RequestBody MfaCodeRequest request, HttpServletRequest httpRequest) {
        return authService.loginMfa(currentUser, request, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/mfa/setup")
    MfaSetupResponse mfaSetup(@AuthenticationPrincipal CurrentUser currentUser, HttpServletRequest httpRequest) {
        return authService.mfaSetup(currentUser, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/mfa/confirm")
    LoginResponse mfaConfirm(@AuthenticationPrincipal CurrentUser currentUser,
                             @Valid @RequestBody MfaCodeRequest request, HttpServletRequest httpRequest) {
        return authService.mfaConfirm(currentUser, request, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/password")
    LoginResponse changePassword(@AuthenticationPrincipal CurrentUser currentUser,
                                 @Valid @RequestBody ChangePasswordRequest request, HttpServletRequest httpRequest) {
        return authService.changePassword(currentUser, request, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal CurrentUser currentUser, HttpServletRequest httpRequest) {
        authService.logout(currentUser, clientIpResolver.resolve(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal CurrentUser currentUser) {
        return authService.me(currentUser);
    }
}
