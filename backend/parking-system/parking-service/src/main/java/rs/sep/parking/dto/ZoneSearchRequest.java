package rs.sep.parking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ZoneSearchRequest(List<@NotNull @Valid SearchCriterion> criteria) {

    public List<SearchCriterion> criteriaOrEmpty() {
        return criteria == null ? List.of() : criteria;
    }
}
