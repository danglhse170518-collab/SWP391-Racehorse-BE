package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/** Xóa bản ghi tạo nhầm trước khi phát sinh lịch sử nghiệp vụ. */
@Service
@Transactional
@RequiredArgsConstructor
public class TrainerDeleteService {
    private final EntityManager em;
    private final TrainingPlanRepository plans;
    private final TrainingSessionRepository sessions;
    private final SessionCancelRequestRepository cancellations;
    private final TrainingSimulationRunRepository runs;
    private final VitalSignRepository vitals;
    private final TrainingShiftService shifts;
    private final Clock clock;

    private <T> T lock(Class<T> type, Number id) {
        T row = em.find(type, id, LockModeType.PESSIMISTIC_WRITE);
        if (row == null) throw ApiException.notFound("Không tìm thấy dữ liệu cần xóa.");
        return row;
    }

    public void template(Integer id, AuthUser user) {
        var template = lock(TrainingPlanTemplate.class, id);
        if (template.isSystemDefault() || template.getCreatedBy() == null
                || !user.id().equals(template.getCreatedBy().getId()))
            throw ApiException.forbidden("Chỉ được xóa mẫu tự tạo.");
        if (plans.existsByTemplate_Id(id))
            throw ApiException.conflict("Mẫu đã được sử dụng trong giáo án, không thể xóa.");
        em.remove(template);
    }

    public void plan(Long id, AuthUser user) {
        var plan = lock(TrainingPlan.class, id);
        TrainingAccess.requireResponsibleTrainer(plan.getHorse(), user);
        if (plan.getStatus() != PlanStatus.ACTIVE || sessions.existsByPlan_Id(id))
            throw ApiException.conflict("Chỉ xóa được giáo án đang mở chưa có buổi tập.");
        em.remove(plan);
    }

    public void session(Long id, AuthUser user) {
        var session = lock(TrainingSession.class, id);
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
        if (session.getStatus() != SessionStatus.PLANNED || TrainingRules.hasStarted(session, LocalDateTime.now(clock)))
            throw ApiException.conflict("Chỉ được xóa buổi đã lên lịch khi chưa đến ca.");
        if (session.getCompletedAt() != null || session.getEvaluatedAt() != null || !session.getVideos().isEmpty()
                || cancellations.existsBySession_Id(id) || runs.existsBySession_Id(id) || vitals.existsBySession_Id(id))
            throw ApiException.conflict("Buổi tập đã có dữ liệu liên quan. Hãy dùng Hủy buổi tập để giữ lịch sử.");
        var date = session.getSessionDate();
        var shift = TrainingShiftService.shiftOf(session);
        if (shift != null) shifts.lock(date, shift);
        em.remove(session);
        shifts.releaseIfEmpty(date, shift);
    }

    public void diet(Long id, AuthUser user) {
        var diet = lock(DietPlan.class, id);
        if (!user.id().equals(diet.getProposedBy().getId()))
            throw ApiException.forbidden("Chỉ người đề xuất được xóa khẩu phần.");
        if (diet.getStatus() != DietPlanStatus.PROPOSED && diet.getStatus() != DietPlanStatus.RETURNED)
            throw ApiException.conflict("Chỉ xóa được khẩu phần chờ duyệt hoặc bị trả lại.");
        em.remove(diet);
    }
}
