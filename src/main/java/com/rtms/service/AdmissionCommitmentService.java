package com.rtms.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.UpdateCommitmentRequest;
import com.rtms.dto.response.AdmissionCommitment;
import com.rtms.entity.CommitmentRevision;
import com.rtms.exception.ApiException;
import com.rtms.repository.CommitmentRevisionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdmissionCommitmentService {
    private final CommitmentRevisionRepository revisions;
    private final ObjectMapper json;

    public AdmissionCommitment current() {
        return revisions.findTopByOrderByIdDesc().map(this::read).orElse(AdmissionCommitment.ORIGINAL);
    }

    public AdmissionCommitment version(String version) {
        if (version == null) throw ApiException.notFound("Hồ sơ chưa có xác nhận cam kết.");
        if (AdmissionCommitment.ORIGINAL.version().equals(version)) return AdmissionCommitment.ORIGINAL;
        return revisions.findByVersionCode(version).map(this::read)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiên bản cam kết."));
    }

    @Transactional
    public AdmissionCommitment publish(AuthUser manager, UpdateCommitmentRequest request) {
        AdmissionCommitment previous = current();
        String stale = "Cam kết đã thay đổi. Vui lòng tải lại trước khi chỉnh sửa.";
        if (!previous.version().equals(request.version())) throw ApiException.conflict(stale);
        String title = request.title().strip();
        if (previous.title().equals(title) && previous.rows().equals(request.rows())) return previous;

        int revision = Integer.parseInt(previous.version().substring(2)) + 1;
        var next = new AdmissionCommitment(title, "1." + revision, request.rows(), AdmissionCommitment.BUTTON);
        try {
            // Hai quản lý cùng sửa một bản sẽ tạo cùng mã. Ràng buộc UNIQUE chỉ cho phép một lần lưu.
            revisions.saveAndFlush(new CommitmentRevision(next.version(), json.writeValueAsString(next), manager.id()));
            return next;
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict(stale);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể lưu nội dung cam kết.", ex);
        }
    }

    private AdmissionCommitment read(CommitmentRevision revision) {
        try {
            return json.readValue(revision.getContentJson(), AdmissionCommitment.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không đọc được cam kết " + revision.getVersionCode(), ex);
        }
    }
}
