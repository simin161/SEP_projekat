package rs.sep.parking.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import rs.sep.parking.common.CurrentUser;
import rs.sep.parking.dto.ParkingOrderRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.service.ParkingOrderService;

@RestController
@RequestMapping("/api/parking-orders")
@RequiredArgsConstructor
public class ParkingOrderController {

    private final ParkingOrderService parkingOrderService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ParkingOrderResponse create(@RequestBody @Valid ParkingOrderRequest request, @AuthenticationPrincipal Jwt jwt) {
        return parkingOrderService.create(request, CurrentUser.id(jwt));
    }
}
