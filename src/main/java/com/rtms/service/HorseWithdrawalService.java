package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RequestHorseWithdrawal;
import com.rtms.dto.response.HorseWithdrawalResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseWithdrawal;
import com.rtms.entity.HorseWithdrawal.Status;
import com.rtms.entity.enums.DepartureType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.HorseWithdrawalRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class HorseWithdrawalService {
    private static final int NOTICE_DAYS = 30;
    private final HorseRepository horses;
    private final HorseWithdrawalRepository withdrawals;
    private final NotificationService notifications;
    private final AuditLogService audit;
    private final Clock clock;

    @Transactional
    public HorseWithdrawalResponse request(Long horseId, RequestHorseWithdrawal input, AuthUser me) {
        Horse horse = ownedHorseForUpdate(horseId, me);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.isExternal()) {
            throw ApiException.conflict("Chỉ được yêu cầu rút ngựa đang ở câu lạc bộ.");
        }
        if (pending(horseId).isPresent()) {
            throw ApiException.conflict("Ngựa đã có yêu cầu rút đang chờ bàn giao.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate earliest = now.toLocalDate().plusDays(NOTICE_DAYS);
        LocalDate date = input == null || input.withdrawalDate() == null ? earliest : input.withdrawalDate();
        if (date.isBefore(earliest)) {
            throw ApiException.badRequest("Cần báo trước ít nhất " + NOTICE_DAYS
                    + " ngày. Ngày rút sớm nhất là " + CareAccess.date(earliest) + ".");
        }
        String reason = input == null ? null : input.reason();
        var request = withdrawals.save(new HorseWithdrawal(horse, now, date,
                reason == null || reason.isBlank() ? null : reason.strip()));
        announce(request, "HORSE_WITHDRAWAL_REQUEST", "Yêu cầu rút ngựa mới");
        return HorseWithdrawalResponse.from(request, now.toLocalDate());
    }

    @Transactional(readOnly = true)
    public PageResponse<HorseWithdrawalResponse> list(AuthUser me, Long horseId, Status status, int page, int size) {
        Long ownerId = switch (me.role()) {
            case CLUB_MANAGER -> null;
            case HORSE_OWNER -> me.id();
            default -> throw ApiException.forbidden("Bạn không có quyền xem yêu cầu rút ngựa.");
        };
        if (page < 0 || size < 1) throw ApiException.badRequest("Trang hoặc số dòng không hợp lệ.");
        var result = withdrawals.search(ownerId, horseId, status, PageRequest.of(page, Math.min(size, 100)));
        LocalDate today = LocalDate.now(clock);
        return PageResponse.of(result, request -> HorseWithdrawalResponse.from(request, today));
    }

    @Transactional
    public HorseWithdrawalResponse cancel(Long horseId, Long requestId, AuthUser me) {
        ownedHorseForUpdate(horseId, me);
        var request = pending(horseId)
                .filter(w -> w.getId().equals(requestId) && w.getOwner().getId().equals(me.id()))
                .orElseThrow(() -> ApiException.conflict("Không còn yêu cầu rút ngựa này để hủy."));
        LocalDateTime now = LocalDateTime.now(clock);
        request.close(Status.CANCELLED, now);
        announce(request, "HORSE_WITHDRAWAL_CANCEL", "Chủ ngựa đã hủy yêu cầu rút ngựa");
        return HorseWithdrawalResponse.from(request, now.toLocalDate());
    }

    /** Trong cùng giao dịch xuất chuồng, sau khi khóa ngựa và trước khi giải phóng ô chuồng. */
    void onDeparture(Horse horse, DepartureType type, LocalDate day, LocalDateTime now) {
        var pending = pending(horse.getId());
        if (type != DepartureType.WITHDRAWN) {
            pending.ifPresent(w -> w.close(Status.CLOSED, now));
            return;
        }
        var request = pending.filter(w -> horse.getOwner() != null
                        && w.getOwner().getId().equals(horse.getOwner().getId()))
                .orElseThrow(() -> ApiException.conflict("Chưa có yêu cầu rút ngựa của chủ ngựa."));
        if (day.isBefore(request.getWithdrawalDate())) {
            throw ApiException.conflict("Chỉ được bàn giao ngựa từ ngày "
                    + CareAccess.date(request.getWithdrawalDate()) + " theo yêu cầu của chủ ngựa.");
        }
        request.close(Status.COMPLETED, now);
    }

    private Optional<HorseWithdrawal> pending(Long horseId) {
        return withdrawals.findByHorse_IdAndStatus(horseId, Status.PENDING);
    }

    private Horse ownedHorseForUpdate(Long id, AuthUser me) {
        if (me.role() != RoleCode.HORSE_OWNER) throw ApiException.forbidden("Chỉ chủ ngựa được gửi hoặc hủy yêu cầu.");
        return horses.findForUpdate(id)
                .filter(h -> h.getOwner() != null && h.getOwner().getId().equals(me.id()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    private void announce(HorseWithdrawal request, String action, String title) {
        Horse horse = request.getHorse();
        String summary = title + ". Ngựa " + horse.getName() + " (" + horse.getCode()
                + "), ngày rút dự kiến " + CareAccess.date(request.getWithdrawalDate()) + ".";
        audit.log(request.getOwner(), action, "horse_withdrawal_requests", request.getId(), summary);
        notifications.notifyRole(RoleCode.CLUB_MANAGER, title, summary, "/manager/horses");
    }
}
