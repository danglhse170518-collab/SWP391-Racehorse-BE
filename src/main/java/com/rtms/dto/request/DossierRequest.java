package com.rtms.dto.request;

import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseSex;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Thông tin ngựa trong hồ sơ nhập chuồng (BR-06, BR-07, BR-53).
 * Ảnh ngựa và giấy tờ tải lên bằng API riêng; previousRaces gửi cả danh sách, thay thế danh sách cũ.
 */
public record DossierRequest(
        @NotBlank(message = "Vui lòng nhập tên ngựa.")
        @Size(max = 100, message = "Tên ngựa tối đa 100 ký tự.")
        String name,

        @NotNull(message = "Vui lòng chọn giống ngựa.")
        HorseBreed breed,

        @NotNull(message = "Vui lòng nhập ngày sinh.")
        @PastOrPresent(message = "Ngày sinh không được ở tương lai.")
        LocalDate birthDate,

        @NotNull(message = "Vui lòng chọn giới tính.")
        HorseSex sex,

        @Size(max = 50, message = "Màu lông tối đa 50 ký tự.")
        String color,

        @NotBlank(message = "Vui lòng nhập số microchip.")
        @Pattern(regexp = "^[0-9]{15}$", message = "Số microchip gồm đúng 15 chữ số.")
        String microchipId,

        @Size(max = 30, message = "Số đăng ký tối đa 30 ký tự.")
        String registrationNo,

        @Valid ParentRequest sire,

        @Valid ParentRequest dam,

        @Size(max = 1000, message = "Tiền sử bệnh tối đa 1000 ký tự.")
        String declaredMedicalHistory,

        @Size(max = 50, message = "Tối đa 50 cuộc đua trước đây.")
        List<@Valid PreviousRaceRequest> previousRaces
) {}
