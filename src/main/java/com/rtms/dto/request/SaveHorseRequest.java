package com.rtms.dto.request;

import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseSex;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SaveHorseRequest(
        @NotBlank @Size(max = 100) String name,
        HorseBreed breed,
        @PastOrPresent LocalDate birthDate,
        @NotNull HorseSex sex,
        @Size(max = 50) String color,
        @Pattern(regexp = "[0-9]{15}", message = "Mã microchip phải gồm 15 chữ số.") String microchipId,
        @Size(max = 30) String registrationNo,
        @Positive(message = "ID ngựa bố phải lớn hơn 0; để trống nếu chưa có thông tin.") Long sireId,
        @Positive(message = "ID ngựa mẹ phải lớn hơn 0; để trống nếu chưa có thông tin.") Long damId,
        boolean external,
        Long ownerId,
        @DecimalMin("0.1") @Digits(integer = 4, fraction = 1) BigDecimal weightKg,
        @Size(max = 1000) String declaredMedicalHistory
) {
    public SaveHorseRequest {
        microchipId = HorseIdentifiers.optional(microchipId);
        registrationNo = HorseIdentifiers.optional(registrationNo);
    }
}
