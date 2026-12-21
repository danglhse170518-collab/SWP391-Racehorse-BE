package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStockCountRequest;
import com.rtms.dto.request.StockCountItemRequest;
import com.rtms.dto.response.StockCountResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.exception.ApiException;
import com.rtms.repository.StockCountRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Kiểm kê: số đếm được thay số sổ sách, chênh lệch thành điều chỉnh có lý do bắt buộc, không sửa được và
 * ghi audit log (BR-43). Thiếu hụt là hao hụt của trung tâm; vượt ngưỡng thì báo Club Manager (BR-46).
 */
@Service
@RequiredArgsConstructor
public class StockCountService {

    private static final List<SupplyTxType> USAGE = List.of(SupplyTxType.FEEDING, SupplyTxType.PRESCRIPTION);

    private final StockCountRepository stockCountRepository;
    private final UserRepository userRepository;
    private final SupplyService supplyService;
    private final StallService stallService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final CareTaskSettings settings;

    @Transactional
    public StockCountResponse create(CreateStockCountRequest req, AuthUser user) {
        StableArea area = stallService.getArea(req.areaId());
        User by = userRepository.getReferenceById(user.id());
        LocalDateTime since = stockCountRepository.findFirstByArea_IdOrderByCountedAtDesc(area.getId())
                .map(StockCount::getCountedAt).orElse(null);

        Set<Integer> seen = new HashSet<>();
        for (StockCountItemRequest line : req.items()) {
            if (!seen.add(line.supplyId())) throw ApiException.badRequest("Một vật tư bị nhập hai lần.");
        }

        StockCount count = stockCountRepository.save(StockCount.builder().area(area).countedBy(by)
                .countedAt(LocalDateTime.now()).note(CareAccess.isBlank(req.note()) ? null : req.note().trim()).build());

        List<String> highLosses = new ArrayList<>();
        StringBuilder audit = new StringBuilder("Kiểm kê " + area.getName() + ":");
        for (StockCountItemRequest line : req.items()) {
            Supply supply = supplyService.getSupply(line.supplyId());
            // Đếm 0 vẫn được, để dọn số liệu đã ghi nhầm kho.
            if (line.countedQuantity().signum() > 0) supplyService.checkAreaFitsCategory(area, supply);
            BigDecimal book = supplyService.bookQuantity(supply.getId(), area.getId());
            BigDecimal diff = line.countedQuantity().subtract(book);
            String reason = CareAccess.isBlank(line.reason()) ? null : line.reason().trim();
            if (diff.signum() != 0 && reason == null) {
                throw ApiException.badRequest("Vui lòng ghi lý do chênh lệch của " + supply.getName() + ".");
            }
            count.getItems().add(StockCountItem.builder().stockCount(count).supply(supply).bookQuantity(book)
                    .countedQuantity(line.countedQuantity()).difference(diff).reason(reason).build());
            if (diff.signum() == 0) continue;

            SupplyTxType type = diff.signum() < 0 ? SupplyTxType.LOSS : SupplyTxType.ADJUSTMENT;
            supplyService.move(supply, area, diff, type, null, by, supply.getUnitPrice(), "STOCK_COUNT",
                    count.getId(), reason);
            audit.append(' ').append(supply.getName()).append(' ').append(CareAccess.qty(book)).append("→")
                    .append(CareAccess.qty(line.countedQuantity())).append(" (").append(reason).append(");");
            if (diff.signum() < 0) {
                String loss = lossAboveLimit(supply, area, since);
                if (loss != null) highLosses.add(loss);
            }
        }
        // Mốc sau mọi điều chỉnh, để lần kiểm kê sau không tính lại hao hụt của lần này.
        count.setCountedAt(LocalDateTime.now());
        auditLogService.log(by, "STOCK_COUNT", "stock_counts", count.getId(), audit.toString());
        if (!highLosses.isEmpty()) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Hao hụt vượt mức tại " + area.getName(),
                    "Hao hụt trên " + settings.lossAlertPct() + "% lượng đã dùng: " + String.join("; ", highLosses) + ".",
                    "/stock-counts/" + count.getId());
        }
        return StockCountResponse.from(count);
    }

    /** Hao hụt kể từ lần kiểm kê trước so với lượng đã dùng; trả về mô tả khi vượt ngưỡng, ngược lại null. */
    private String lossAboveLimit(Supply supply, StableArea area, LocalDateTime since) {
        BigDecimal loss = supplyService.sumMovements(supply.getId(), area.getId(), List.of(SupplyTxType.LOSS), since).negate();
        BigDecimal used = supplyService.sumMovements(supply.getId(), area.getId(), USAGE, since).negate();
        if (loss.signum() <= 0) return null;
        if (used.signum() <= 0) return supply.getName() + " mất " + CareAccess.qty(loss) + " " + supply.getUnit();
        BigDecimal pct = loss.multiply(BigDecimal.valueOf(100)).divide(used, 1, RoundingMode.HALF_UP);
        return pct.compareTo(BigDecimal.valueOf(settings.lossAlertPct())) > 0
                ? supply.getName() + " " + pct.stripTrailingZeros().toPlainString() + "%" : null;
    }

    @Transactional(readOnly = true)
    public PageResponse<StockCountResponse> list(Integer areaId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return PageResponse.of(stockCountRepository.search(areaId, pageable), StockCountResponse::summary);
    }

    @Transactional(readOnly = true)
    public StockCountResponse get(Long id) {
        return StockCountResponse.from(stockCountRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiếu kiểm kê.")));
    }
}
