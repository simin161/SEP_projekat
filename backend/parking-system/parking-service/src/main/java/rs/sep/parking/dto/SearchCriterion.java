package rs.sep.parking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import rs.sep.parking.model.enums.SearchOperator;

public record SearchCriterion(@NotBlank String field, @NotNull SearchOperator operator, @NotNull String value) {}

