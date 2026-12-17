package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.TrainingTemplateRequest;
import com.rtms.dto.response.TrainingTemplateResponse;
import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.exception.ApiException;
import com.rtms.repository.TrainingPlanTemplateRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Head Trainer tạo và sửa giáo án mẫu; mẫu khởi tạo cũng sửa được. Giáo án đã áp dụng giữ thông số riêng. */
@Service
@RequiredArgsConstructor
public class TrainingTemplateService {

    private final TrainingPlanTemplateRepository templates;
    private final UserRepository users;

    @Transactional
    public TrainingTemplateResponse create(TrainingTemplateRequest r, AuthUser actor) {
        String name = r.name().trim();
        if (templates.findByName(name).isPresent()) throw nameTaken();
        TrainingPlanTemplate t = TrainingPlanTemplate.builder().active(true).systemDefault(false)
                .createdBy(users.getReferenceById(actor.id())).build();
        apply(t, r, name);
        return TrainingTemplateResponse.from(templates.saveAndFlush(t), true);
    }

    @Transactional
    public TrainingTemplateResponse update(Integer id, TrainingTemplateRequest r, AuthUser actor) {
        TrainingPlanTemplate t = templates.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giáo án mẫu."));
        if (r.version() == null) throw ApiException.badRequest("Thiếu phiên bản (version) của giáo án mẫu.");
        if (!r.version().equals(t.getVersion())) {
            throw ApiException.conflict("TEMPLATE_VERSION_CONFLICT",
                    "Giáo án mẫu vừa được người khác cập nhật. Vui lòng tải lại.");
        }
        String name = r.name().trim();
        if (templates.findByName(name).filter(o -> !o.getId().equals(id)).isPresent()) throw nameTaken();
        apply(t, r, name);
        try {
            return TrainingTemplateResponse.from(templates.saveAndFlush(t), true);
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
            throw ApiException.conflict("TEMPLATE_VERSION_CONFLICT",
                    "Giáo án mẫu vừa được người khác cập nhật. Vui lòng tải lại.");
        }
    }

    private static void apply(TrainingPlanTemplate t, TrainingTemplateRequest r, String name) {
        t.setPhase(r.phase());
        t.setName(name);
        t.setMinAgeYears(r.minAgeYears());
        t.setSessionsPerWeek(r.sessionsPerWeek());
        t.setMinDistanceM(r.minDistanceM());
        t.setMaxDistanceM(r.maxDistanceM());
        t.setLightPct(r.lightPct());
        t.setMediumPct(r.mediumPct());
        t.setHeavyPct(r.heavyPct());
    }

    private static ApiException nameTaken() {
        return ApiException.conflict("TEMPLATE_NAME_TAKEN", "Tên giáo án mẫu đã được dùng.");
    }
}
