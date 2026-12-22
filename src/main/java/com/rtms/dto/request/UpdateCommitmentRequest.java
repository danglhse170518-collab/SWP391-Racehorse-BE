package com.rtms.dto.request;

import com.rtms.dto.response.AdmissionCommitment.Row;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateCommitmentRequest(
        @NotBlank @Size(max = 32) String version,
        @NotBlank @Size(max = 255) String title,
        @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid Row> rows) {}
