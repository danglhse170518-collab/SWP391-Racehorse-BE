package com.rtms.dto.request;

import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseSex;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Thông tin ngựa trong hồ sơ nhập chuồng (BR-53). */
public record DossierRequest(
        @NotBlank(message = "Vui lòng nhập tên ngựa.")
        @Size(max = 100, message = "Tên ngựa tối đa 100 ký tự.")
        String name,

        @NotNull(message = "Vui lòng nhập ngày sinh.")
        @PastOrPresent(message = "Ngày sinh không được ở tương lai.")
        LocalDate birthDate,

        @NotNull(message = "Vui lòng chọn giới tính.")
        HorseSex sex,

        @Size(max = 50, message = "Màu lông tối đa 50 ký tự.")
        String color,

        @Pattern(regexp = "^[0-9]{15}$", message = "Số microchip gồm đúng 15 chữ số.")
        String microchipId,

        @Size(max = 30, message = "Số đăng ký tối đa 30 ký tự.")
        String registrationNo,

        @Valid ParentRequest sire,

        @Valid ParentRequest dam,

        HorseBreed breed,

        /** Bệnh sử chủ ngựa biết, bác sĩ đọc trước khi khám nhập chuồng (BR-53). */
        @Size(max = 1000, message = "Bệnh sử tối đa 1000 ký tự.")
        String declaredMedicalHistory,

        /** Các cuộc đua trước khi vào trung tâm; null = giữ nguyên danh sách cũ khi sửa, [] = xoá hết. */
        @Valid @Size(max = 50, message = "Tối đa 50 cuộc đua trước.")
        java.util.List<PreviousRaceRequest> previousRaces,

        /** Gói dịch vụ chủ ngựa chọn; để trống = Gói cơ bản. */
        com.rtms.entity.enums.ServicePackage servicePackage
) {
    public DossierRequest {
        microchipId = HorseIdentifiers.optional(microchipId);
        registrationNo = HorseIdentifiers.optional(registrationNo);
    }
}
