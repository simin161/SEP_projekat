package rs.sep.parking.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import rs.sep.parking.dto.ZoneResponse;
import rs.sep.parking.dto.ZoneSearchRequest;
import rs.sep.parking.service.ZoneService;

import java.util.List;

@RestController
@RequestMapping("/api/zones")
@RequiredArgsConstructor
public class ZoneController {

    private final ZoneService zoneService;

    @PostMapping
    public List<ZoneResponse> search(@RequestBody(required = false) @Valid ZoneSearchRequest request){
        return zoneService.search(request == null ? List.of() : request.criteriaOrEmpty());
    }
}
