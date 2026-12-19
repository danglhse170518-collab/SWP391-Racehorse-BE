package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.DirectPurchaseRequest;
import com.rtms.dto.request.RecordLossRequest;
import com.rtms.dto.request.SaveSupplyRequest;
import com.rtms.dto.response.SupplyResponse;
import com.rtms.dto.response.SupplyStockResponse;
import com.rtms.dto.response.SupplyTransactionResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.exception.ApiException;
import com.rtms.repository.SupplyRepository;
import com.rtms.repository.SupplyStockRepository;
import com.rtms.repository.SupplyTransactionRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Danh mục vật tư và mọi thay đổi tồn kho (BR-27, BR-43, BR-46). */
@Service
@RequiredArgsConstructor
public class SupplyService {

    public static final String LINK_STOCK = "/supplies/stocks";

    private final SupplyRepository supplyRepository;
    private final SupplyStockRepository stockRepository;
    private final SupplyTransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final StallService stallService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    // ---------- Danh mục ----------

    @Transactional(readOnly = true)
    public List<SupplyResponse> search(SupplyCategory category, String q, boolean activeOnly) {
        String keyword = CareAccess.isBlank(q) ? null : q.trim();
        return supplyRepository.search(category, keyword, activeOnly).stream().map(SupplyResponse::from).toList();
    }

    @Transactional
    public SupplyResponse create(SaveSupplyRequest req) {
        String code = req.code().trim().toUpperCase();
        if (supplyRepository.existsByCodeIgnoreCase(code)) {
            throw ApiException.conflict("Mã vật tư " + code + " đã có.");
        }
        Supply s = new Supply();
        apply(s, req, code);
        return SupplyResponse.from(supplyRepository.save(s));
    }

    @Transactional
    public SupplyResponse update(Integer id, SaveSupplyRequest req) {
        Supply s = getSupply(id);
        String code = req.code().trim().toUpperCase();
        if (supplyRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw ApiException.conflict("Mã vật tư " + code + " đã có.");
        }
        apply(s, req, code);
        return SupplyResponse.from(s);
    }

    private void apply(Supply s, SaveSupplyRequest req, String code) {
        s.setCode(code);
        s.setName(req.name().trim());
        s.setCategory(req.category());
        s.setUnit(req.unit().trim());
        s.setUnitPrice(req.unitPrice());
        s.setMinLevel(req.minLevel());
        if (req.active() != null) s.setActive(req.active());
    }

    @Transactional(readOnly = true)
    public Supply getSupply(Integer id) {
        return supplyRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy vật tư."));
    }

    /** Vật tư đang dùng, đúng loại yêu cầu (category null = loại nào cũng được). */
    @Transactional(readOnly = true)
    public Supply getActiveSupply(Integer id, SupplyCategory category) {
        Supply s = getSupply(id);
        if (!s.isActive()) {
            throw ApiException.badRequest("Vật tư " + s.getName() + " đã ngừng sử dụng.");
        }
        if (category != null && s.getCategory() != category) {
            throw ApiException.badRequest(s.getName() + " không thuộc loại " + category.getDisplayName().toLowerCase() + ".");
        }
        return s;
    }

    // ---------- Tồn kho ----------

    /** Tồn kho theo khu, món dưới mức tối thiểu lên đầu. Groom chỉ xem khu mình phụ trách. */
    @Transactional(readOnly = true)
    public List<SupplyStockResponse> stocks(Integer areaId, AuthUser user) {
        List<SupplyStock> rows;
        if (user.role() == RoleCode.GROOM) {
            List<Integer> mine = stallService.areaIdsOfGroom(user.id());
            if (mine.isEmpty()) return List.of();
            if (areaId != null && !mine.contains(areaId)) {
                throw ApiException.forbidden("Bạn chỉ xem được kho của khu mình phụ trách.");
            }
            rows = stockRepository.findInAreas(areaId, mine);
        } else {
            rows = stockRepository.findByArea(areaId);
        }
        return rows.stream().map(SupplyStockResponse::from)
                .sorted(Comparator.comparing(SupplyStockResponse::low).reversed()
                        .thenComparing(SupplyStockResponse::areaName)
                        .thenComparing(SupplyStockResponse::supplyName))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<SupplyTransactionResponse> transactions(Integer areaId, Integer supplyId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return PageResponse.of(transactionRepository.search(areaId, supplyId, pageable), SupplyTransactionResponse::from);
    }

    /** Số tồn trên sổ sách. */
    @Transactional(readOnly = true)
    public BigDecimal bookQuantity(Integer supplyId, Integer areaId) {
        return stockRepository.findById(new SupplyStockId(supplyId, areaId))
                .map(SupplyStock::getQuantity).orElse(BigDecimal.ZERO);
    }

    /** Tổng lượng (có dấu) theo loại biến động kể từ một mốc (null = từ đầu). */
    @Transactional(readOnly = true)
    public BigDecimal sumMovements(Integer supplyId, Integer areaId, Collection<SupplyTxType> types,
                                   LocalDateTime since) {
        return transactionRepository.sumQuantity(supplyId, areaId, types, since);
    }

    /** Club Manager nhập kho do mua trực tiếp. Giá mua chỉ lưu ở giao dịch, không đổi đơn giá danh mục. */
    @Transactional
    public SupplyTransactionResponse purchase(DirectPurchaseRequest req, AuthUser user) {
        Supply supply = getActiveSupply(req.supplyId(), null);
        StableArea area = stallService.getArea(req.areaId());
        checkAreaFitsCategory(area, supply);
        SupplyTransaction tx = move(supply, area, req.quantity(), SupplyTxType.STOCK_IN, null,
                userRepository.getReferenceById(user.id()), req.unitPrice(), "PURCHASE", null, "Mua trực tiếp");
        return SupplyTransactionResponse.from(tx);
    }

    /** Club Manager ghi hao hụt (hư hỏng). Tính vào trung tâm, không tính cho chủ ngựa (BR-46). */
    @Transactional
    public SupplyTransactionResponse recordLoss(RecordLossRequest req, AuthUser user) {
        Supply supply = getSupply(req.supplyId());
        StableArea area = stallService.getArea(req.areaId());
        User by = userRepository.getReferenceById(user.id());
        SupplyTransaction tx = move(supply, area, req.quantity().negate(), SupplyTxType.LOSS, null, by,
                supply.getUnitPrice(), "LOSS", null, req.reason().trim());
        auditLogService.log(by, "RECORD_LOSS", "supply_transactions", tx.getId(),
                supply.getName() + " - " + CareAccess.qty(req.quantity()) + " " + supply.getUnit()
                        + " tại " + area.getName() + ": " + req.reason().trim());
        return SupplyTransactionResponse.from(tx);
    }

    /** Thuốc chỉ để ở kho thuốc; kho thuốc chỉ chứa thuốc (BR-44). */
    void checkAreaFitsCategory(StableArea area, Supply supply) {
        boolean medicine = supply.getCategory() == SupplyCategory.MEDICINE;
        if (medicine && !area.isMedicineStore()) {
            throw ApiException.badRequest("Thuốc chỉ được để ở kho thuốc.");
        }
        if (!medicine && area.isMedicineStore()) {
            throw ApiException.badRequest("Kho thuốc chỉ chứa thuốc.");
        }
    }

    /**
     * Cộng (delta dương) hoặc trừ (delta âm) kho và ghi giao dịch. Chỉ cho phép tồn âm khi cho ngựa ăn, và báo
     * Club Manager kiểm kê (BR-27); không ghi hao hụt quá số đang có.
     * Khi tồn vừa xuống dưới mức tối thiểu thì báo Groom của khu và Club Manager.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SupplyTransaction move(Supply supply, StableArea area, BigDecimal delta, SupplyTxType type, Horse horse,
                                  User by, BigDecimal unitPrice, String sourceType, Long sourceId, String note) {
        SupplyStock stock = stockRepository.findForUpdate(supply.getId(), area.getId()).orElseGet(() ->
                stockRepository.save(SupplyStock.builder().id(new SupplyStockId(supply.getId(), area.getId()))
                        .supply(supply).area(area).quantity(BigDecimal.ZERO).build()));
        BigDecimal before = stock.getQuantity();
        BigDecimal after = before.add(delta);
        if (after.signum() < 0 && delta.signum() < 0
                && (supply.getCategory() != SupplyCategory.FEED || type == SupplyTxType.LOSS)) {
            throw ApiException.conflict("Không đủ " + supply.getName() + " trong kho. Còn "
                    + CareAccess.qty(before) + " " + supply.getUnit() + ".");
        }
        stock.setQuantity(after);

        SupplyTransaction tx = transactionRepository.save(SupplyTransaction.builder().supply(supply).area(area)
                .horse(horse).txType(type).quantity(delta).unitPrice(unitPrice).createdBy(by)
                .sourceType(sourceType).sourceId(sourceId).note(note).build());

        if (after.signum() < 0 && before.signum() >= 0) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Kho bị lệch, cần kiểm kê",
                    supply.getName() + " tại " + area.getName() + " trên sổ sách còn " + CareAccess.qty(after) + " "
                            + supply.getUnit() + ". Vui lòng đếm lại và ghi phiếu kiểm kê.", LINK_STOCK);
        }
        BigDecimal min = supply.getMinLevel();
        if (min != null && after.compareTo(min) < 0 && before.compareTo(min) >= 0) {
            notifyLowStock(supply, area, after);
        }
        return tx;
    }

    private void notifyLowStock(Supply supply, StableArea area, BigDecimal after) {
        String title = "Sắp hết " + supply.getName();
        String content = supply.getName() + " tại " + area.getName() + " còn " + CareAccess.qty(after) + " "
                + supply.getUnit() + ", dưới mức tối thiểu " + CareAccess.qty(supply.getMinLevel()) + ". Hãy lập phiếu yêu cầu bổ sung.";
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, title, content, LINK_STOCK);
        if (area.isMedicineStore()) {
            notificationService.notifyRole(RoleCode.VETERINARIAN, title, content, LINK_STOCK);
        } else {
            stallService.groomsOfArea(area.getId()).forEach(g -> notificationService.notify(g, title, content, LINK_STOCK));
        }
    }
}
