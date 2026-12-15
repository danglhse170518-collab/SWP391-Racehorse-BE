package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.VitalSignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dựng {@link TrainingSessionResponse} kèm chỉ số mới nhất và quyết định chỗ duy nhất việc che kết quả với chủ ngựa:
 * buổi chưa được đánh giá thì chủ ngựa chỉ thấy lịch, không thấy điểm, nhận xét, video, chỉ số; chủ ngựa gói cơ bản
 * không xem video đánh giá.
 * Mọi đường trả buổi tập (chi tiết, bảng lịch, giáo án, danh sách chủ ngựa) đều đi qua đây để không có đường vòng.
 */
@Component
@RequiredArgsConstructor
public class TrainingSessionPresenter {

    private final VitalSignRepository vitals;

    public TrainingSessionResponse one(TrainingSession s, AuthUser viewer) {
        return one(s, viewer, List.of());
    }

    public TrainingSessionResponse one(TrainingSession s, AuthUser viewer, List<String> warnings) {
        boolean hide = hides(s, viewer);
        VitalSign latest = hide || s.getId() == null ? null
                : vitals.findBySession_IdOrderByRecordedAtDescIdDesc(s.getId()).stream().findFirst().orElse(null);
        return TrainingSessionResponse.of(s, warnings, latest, hide, videosLocked(s, viewer));
    }

    /** Nạp chỉ số của cả danh sách bằng một truy vấn, lấy bản ghi mới nhất theo từng buổi. */
    public List<TrainingSessionResponse> many(Collection<TrainingSession> list, AuthUser viewer) {
        List<Long> ids = list.stream().filter(s -> !hides(s, viewer)).map(TrainingSession::getId).toList();
        Map<Long, VitalSign> latest = new HashMap<>();
        if (!ids.isEmpty()) {
            vitals.findBySession_IdIn(ids).stream()
                    .sorted(Comparator.comparing(VitalSign::getRecordedAt).thenComparing(VitalSign::getId))
                    .forEach(v -> latest.put(v.getSession().getId(), v));
        }
        return list.stream().map(s -> TrainingSessionResponse.of(s, List.of(), latest.get(s.getId()), hides(s, viewer),
                videosLocked(s, viewer))).toList();
    }

    /** Video đánh giá là quyền lợi gói nâng cao: chủ ngựa gói cơ bản không xem được (nhân viên vẫn xem). */
    private static boolean videosLocked(TrainingSession s, AuthUser viewer) {
        return viewer != null && viewer.role() == RoleCode.HORSE_OWNER
                && s.getPlan().getHorse().effectivePackage() == com.rtms.entity.enums.ServicePackage.BASIC;
    }

    private static boolean hides(TrainingSession s, AuthUser viewer) {
        return viewer != null && viewer.role() == RoleCode.HORSE_OWNER && s.getEvaluatedAt() == null;
    }
}
