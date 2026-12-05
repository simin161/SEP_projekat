package rs.sep.parking.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import rs.sep.parking.common.CurrentUser;
import rs.sep.parking.dto.ParkingOrderRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PaymentStartResponse;
import rs.sep.parking.service.ParkingOrderService;
import rs.sep.parking.service.PaymentService;

import java.util.UUID;

@RestController
@RequestMapping("/api/parking-orders")
@RequiredArgsConstructor
public class ParkingOrderController {

    private final ParkingOrderService parkingOrderService;
    private final PaymentService paymentService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ParkingOrderResponse create(@RequestBody @Valid ParkingOrderRequest request, @AuthenticationPrincipal Jwt jwt) {
        return parkingOrderService.create(request, CurrentUser.id(jwt));
    }

    @GetMapping
    public Page<ParkingOrderResponse> list(@AuthenticationPrincipal Jwt jwt, Pageable pageable) {
        return parkingOrderService.list(CurrentUser.id(jwt),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    @GetMapping("/by-payment/{paymentId}")
    public ParkingOrderResponse getByPayment(@PathVariable String paymentId, @AuthenticationPrincipal Jwt jwt) {
        return parkingOrderService.getByPayment(CurrentUser.id(jwt), paymentId);
    }

    /** "Plati": starts payment at the PSP; the frontend redirects the driver to the returned checkoutUrl. */
    @PostMapping("/{orderId}/payment")
    public PaymentStartResponse startPayment(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt jwt) {
        return paymentService.start(CurrentUser.id(jwt), orderId);
    }
}
