package com.rtms.service;

import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class HorseAdmissionAge {
    private static final int MIN_MONTHS = 18;
    private final Clock clock;

    public void requireEligible(LocalDate birthDate) {
        if (birthDate == null) {
            throw ApiException.badRequest("Vui lòng bổ sung ngày sinh của ngựa trước khi nộp hồ sơ.");
        }
        // Cộng từ ngày sinh để xử lý cả ngày 29, 30, 31 khi tháng đích ngắn hơn.
        if (birthDate.plusMonths(MIN_MONTHS).isAfter(LocalDate.now(clock))) {
            throw ApiException.badRequest("Ngựa phải đủ " + MIN_MONTHS + " tháng tuổi để đăng ký gia nhập câu lạc bộ.");
        }
    }
}
