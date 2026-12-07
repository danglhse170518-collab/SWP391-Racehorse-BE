package com.rtms.dto.response;

import java.util.List;

/**
 * Xem trước khi vô hiệu hoá: việc đang phụ trách sẽ chuyển cho người nhận, các lý do chặn,
 * và danh sách người nhận hợp lệ (cùng vai trò, đang hoạt động).
 */
public record HandoverPreviewResponse(Long userId, String role, List<String> stalls, int pendingCareTasks,
                                      List<String> trainerHorses, int activeTrainingPlans, List<String> vetHorses,
                                      long ownerHorsesInCare,
                                      boolean handoverRequired, List<String> blockers, List<Candidate> candidates) {

    public record Candidate(Long id, String fullName, String email) {}
}
