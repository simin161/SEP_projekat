package rs.sep.bank.dto;

import jakarta.validation.constraints.NotBlank;

public record QrCheckRequestDTO(
        @NotBlank String qrText
) {
}