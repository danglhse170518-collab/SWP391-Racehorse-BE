package com.rtms.dto.response;

import java.time.LocalDate;
import java.util.List;

/** Tổng quan huấn luyện trong ngày: lịch tập, cảnh báo chưa xử lý (20 mới nhất) và ngựa đang bị hạn chế. */
public record TrainingDashboardResponse(LocalDate date, List<TrainingSessionResponse> todaySessions, long openAlertCount,
                                        List<ThresholdAlertResponse> openAlerts, List<RestrictedHorseResponse> restrictedHorses) {
}
