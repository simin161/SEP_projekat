package rs.sep.parking.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.parking.common.CurrentUser;
import rs.sep.parking.dto.ParkingSessionResponse;
import rs.sep.parking.service.ParkingSessionService;

import java.util.List;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class ParkingSessionController {

    private final ParkingSessionService parkingSessionService;

    @GetMapping("/active")
    public List<ParkingSessionResponse> active(@AuthenticationPrincipal Jwt jwt) {
        return parkingSessionService.active(CurrentUser.id(jwt));
    }

    @GetMapping
    public Page<ParkingSessionResponse> history(@AuthenticationPrincipal Jwt jwt, Pageable pageable) {
        return parkingSessionService.history(CurrentUser.id(jwt),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }
}
