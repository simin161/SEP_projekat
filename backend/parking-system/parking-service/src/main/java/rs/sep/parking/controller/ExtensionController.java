package rs.sep.parking.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.parking.common.CurrentUser;
import rs.sep.parking.dto.ExtensionOptions;
import rs.sep.parking.dto.ExtensionRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.service.ExtensionService;

import java.util.UUID;

@RestController
@RequestMapping("/api/sessions/{sessionId}/extensions")
@RequiredArgsConstructor
public class ExtensionController {

    private final ExtensionService extensionService;

    @GetMapping("/options")
    public ExtensionOptions options(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt jwt) {
        return extensionService.options(CurrentUser.id(jwt), sessionId);
    }

    @GetMapping("/quote")
    public PriceQuote quote(@PathVariable UUID sessionId, @RequestParam @Positive int durationMinutes,
                            @AuthenticationPrincipal Jwt jwt) {
        return extensionService.quote(CurrentUser.id(jwt), sessionId, durationMinutes);
    }

    /** The returned order is paid through {@code POST /api/parking-orders/{orderId}/payment}. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ParkingOrderResponse start(@PathVariable UUID sessionId, @RequestBody @Valid ExtensionRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        return extensionService.start(CurrentUser.id(jwt), sessionId, request.durationMinutes());
    }
}
