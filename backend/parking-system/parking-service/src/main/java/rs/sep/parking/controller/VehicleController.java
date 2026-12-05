package rs.sep.parking.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import rs.sep.parking.common.CurrentUser;
import rs.sep.parking.dto.VehicleRequest;
import rs.sep.parking.dto.VehicleResponse;
import rs.sep.parking.service.VehicleService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/vehicles")
@RequiredArgsConstructor
public class VehicleController {

    private final VehicleService vehicleService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse create(@RequestBody @Valid VehicleRequest request, @AuthenticationPrincipal Jwt jwt) {
        return vehicleService.create(request, CurrentUser.id(jwt));
    }

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    public List<VehicleResponse> findAllByUser(@AuthenticationPrincipal Jwt jwt) {
        return vehicleService.findAllByUser(CurrentUser.id(jwt));
    }

    @DeleteMapping("/{vehicleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID vehicleId, @AuthenticationPrincipal Jwt jwt) {
        vehicleService.delete(vehicleId, CurrentUser.id(jwt));
    }
}
