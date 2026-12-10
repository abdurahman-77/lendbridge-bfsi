package com.lendbridge.adapter.in.web;

import com.lendbridge.application.SubmitApplicationCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SubmitApplicationRequest(
        @Schema(example = "851234567V") @NotBlank @Size(max = 12) String nic,
        @Schema(example = "Nimal Perera") @NotBlank @Size(min = 2, max = 120) String fullName,
        @Schema(example = "1985-04-12") @NotNull @Past LocalDate dateOfBirth,
        @Schema(example = "0771234567") @NotBlank @Pattern(regexp = "^(\\+94|0)7\\d{8}$") String mobile,
        @Schema(example = "nimal@example.com") @Email @Size(max = 254) String email,
        @Schema(example = "250000") @NotNull @DecimalMin("1000") @DecimalMax("100000000") BigDecimal monthlyIncome,
        @Schema(example = "1500000") @NotNull @DecimalMin("10000") @DecimalMax("50000000") BigDecimal requestedAmount,
        @Schema(example = "48") @Min(6) @Max(120) int tenureMonths,
        @Schema(example = "PL-STD") @NotBlank @Pattern(regexp = "^[A-Z]{2}-[A-Z0-9]{2,8}$") String productCode) {

    public SubmitApplicationCommand toCommand() {
        return new SubmitApplicationCommand(nic, fullName, dateOfBirth, mobile, email, monthlyIncome,
                requestedAmount, tenureMonths, productCode);
    }
}
