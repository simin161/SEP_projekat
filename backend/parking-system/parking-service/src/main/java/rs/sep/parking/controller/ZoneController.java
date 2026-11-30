package rs.sep.parking.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.dto.ZoneResponse;
import rs.sep.parking.dto.ZoneSearchRequest;
import rs.sep.parking.service.ZoneService;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/zones")
@RequiredArgsConstructor
public class ZoneController {

    private final ZoneService zoneService;
    private final Clock clock;

    @PostMapping
    public List<ZoneResponse> search(@RequestBody(required = false) @Valid ZoneSearchRequest request){
        return zoneService.search(request == null ? List.of() : request.criteriaOrEmpty());
    }

    @GetMapping("/{zoneId}/quote")
    public PriceQuote quote(@PathVariable UUID zoneId, @RequestParam @Positive int durationMinutes) {
        return zoneService.quote(zoneId, durationMinutes, clock.instant());
    }
}
