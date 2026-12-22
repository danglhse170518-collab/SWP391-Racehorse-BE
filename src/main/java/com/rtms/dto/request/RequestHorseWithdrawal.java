package com.rtms.dto.request;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RequestHorseWithdrawal(
        LocalDate withdrawalDate,
        @Size(max = 500, message = "Lý do rút ngựa tối đa 500 ký tự.") String reason) {}
