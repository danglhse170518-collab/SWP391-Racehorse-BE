package com.rtms.dto.response;

import java.util.List;

/** Kết quả kiểm tra điều kiện đăng ký: mọi lý do không đạt, không chỉ lý do đầu tiên. */
public record RaceEligibilityResponse(Long raceId, Long horseId, String horseName, boolean eligible,
                                      List<String> reasons) {}
