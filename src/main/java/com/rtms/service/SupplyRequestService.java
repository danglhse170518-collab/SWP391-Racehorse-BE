package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.SubmitSupplyRequest;
import com.rtms.dto.response.SupplyRequestResponse;
import com.rtms.entity.StableArea;
import com.rtms.entity.Supply;
import com.rtms.entity.SupplyRequest;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.entity.enums.SupplyRequestStatus;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.exception.ApiException;
import com.rtms.repository.SupplyRequestRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Phiếu yêu cầu vật tư: Groom cho khu mình, Vet cho kho thuốc; Club Manager duyệt và nhận hàng (BR-28, BR-44). */
@Service
@RequiredArgsConstructor
public class SupplyRequestService {

    private static final String LINK = "/supply-requests";
    private static final List<SupplyRequestStatus> OPEN = List.of(SupplyRequestStatus.PENDING, SupplyRequestStatus.APPROVED);

    private final SupplyRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final SupplyService supplyService;
    private final StallService stallService;
    private final NotificationService notificationService;

    @Transactional
    public SupplyRequestResponse submit(SubmitSupplyRequest req, AuthUser user) {
        Supply supply = supplyService.getActiveSupply(req.supplyId(), null);
        StableArea area;
        if (user.role() == RoleCode.VETERINARIAN) {
            if (supply.getCategory() != SupplyCategory.MEDICINE) {
                throw ApiException.badRequest("Bác sĩ thú y chỉ yêu cầu thuốc cho kho thuốc.");
            }
            area = stallService.getMedicineStore();
        } else {
            if (req.areaId() == null) throw ApiException.badRequest("Vui lòng chọn khu.");
            if (!stallService.areaIdsOfGroom(user.id()).contains(req.areaId())) {
                throw ApiException.forbidden("Bạn chỉ yêu cầu vật tư cho khu mình phụ trách.");
            }
            if (supply.getCategory() == SupplyCategory.MEDICINE) {
                throw ApiException.badRequest("Thuốc do bác sĩ thú y yêu cầu cho kho thuốc.");
            }
            area = stallService.getArea(req.areaId());
        }
        if (requestRepository.existsBySupply_IdAndArea_IdAndStatusIn(supply.getId(), area.getId(), OPEN)) {
            throw ApiException.conflict("Đã có phiếu yêu cầu " + supply.getName() + " cho " + area.getName()
                    + " đang chờ xử lý.");
        }
        SupplyRequest r = requestRepository.save(SupplyRequest.builder().supply(supply).area(area)
                .requestedBy(userRepository.getReferenceById(user.id())).quantity(req.quantity())
                .status(SupplyRequestStatus.PENDING).build());
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Phiếu yêu cầu vật tư mới",
                r.getRequestedBy().getFullName() + " yêu cầu " + CareAccess.qty(req.quantity()) + " "
                        + supply.getUnit() + " " + supply.getName() + " cho " + area.getName() + ".", LINK);
        return SupplyRequestResponse.from(r);
    }

    /** Club Manager xem mọi phiếu; người khác chỉ xem phiếu của mình. */
    @Transactional(readOnly = true)
    public PageResponse<SupplyRequestResponse> list(SupplyRequestStatus status, int page, int size, AuthUser user) {
        Long requester = user.role() == RoleCode.CLUB_MANAGER ? null : user.id();
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return PageResponse.of(requestRepository.search(status, requester, pageable), SupplyRequestResponse::from);
    }

    @Transactional
    public SupplyRequestResponse approve(Long id, AuthUser user) {
        SupplyRequest r = getPending(id);
        r.setStatus(SupplyRequestStatus.APPROVED);
        decide(r, user, null);
        notificationService.notify(r.getRequestedBy(), "Phiếu yêu cầu đã được duyệt",
                "Yêu cầu " + r.getSupply().getName() + " cho " + r.getArea().getName() + " đã được duyệt, chờ nhận hàng.", LINK);
        return SupplyRequestResponse.from(r);
    }

    @Transactional
    public SupplyRequestResponse reject(Long id, String reason, AuthUser user) {
        SupplyRequest r = getPending(id);
        r.setStatus(SupplyRequestStatus.REJECTED);
        decide(r, user, reason.trim());
        notificationService.notify(r.getRequestedBy(), "Phiếu yêu cầu bị từ chối",
                "Yêu cầu " + r.getSupply().getName() + " bị từ chối: " + reason.trim(), LINK);
        return SupplyRequestResponse.from(r);
    }

    /** Đánh dấu đã nhận hàng: chỉ lúc này kho mới được cộng (BR-28). */
    @Transactional
    public SupplyRequestResponse receive(Long id, AuthUser user) {
        SupplyRequest r = requestRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiếu yêu cầu."));
        if (r.getStatus() != SupplyRequestStatus.APPROVED) {
            throw ApiException.conflict("Chỉ nhận hàng cho phiếu đã được duyệt.");
        }
        User by = userRepository.getReferenceById(user.id());
        r.setStatus(SupplyRequestStatus.RECEIVED);
        r.setReceivedBy(by);
        r.setReceivedAt(LocalDateTime.now());
        Supply supply = r.getSupply();
        supplyService.move(supply, r.getArea(), r.getQuantity(), SupplyTxType.STOCK_IN, null, by,
                supply.getUnitPrice(), "SUPPLY_REQUEST", r.getId(), "Nhận hàng theo phiếu yêu cầu");
        notificationService.notify(r.getRequestedBy(), "Đã nhận hàng",
                CareAccess.qty(r.getQuantity()) + " " + supply.getUnit() + " " + supply.getName() + " đã nhập vào "
                        + r.getArea().getName() + ".", LINK);
        return SupplyRequestResponse.from(r);
    }

    private SupplyRequest getPending(Long id) {
        SupplyRequest r = requestRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiếu yêu cầu."));
        if (r.getStatus() != SupplyRequestStatus.PENDING) throw ApiException.conflict("Phiếu này đã được xử lý.");
        return r;
    }

    private void decide(SupplyRequest r, AuthUser user, String note) {
        r.setDecidedBy(userRepository.getReferenceById(user.id()));
        r.setDecidedAt(LocalDateTime.now());
        r.setDecisionNote(note);
    }
}
