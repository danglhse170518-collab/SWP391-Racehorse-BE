package com.rtms.service;

import com.rtms.dto.request.TreatmentExamRequest.Medicine;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.Prescription;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.exception.ApiException;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PrescriptionService {
    private final SupplyService supplies;
    private final StallService stalls;
    private final CostEntryService costs;
    private final EntityManager entityManager;
    private final CareTaskService careTasks;

    /** Cấp thuốc ngay trong giao dịch lưu bệnh án. Khóa các dòng tồn theo cùng thứ tự cho mọi đơn. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void dispense(MedicalRecord exam, List<Medicine> medicines) {
        if (medicines == null || medicines.isEmpty()) return;
        if (medicines.stream().map(Medicine::supplyId).distinct().count() != medicines.size()) {
            throw ApiException.badRequest("Mỗi thuốc chỉ được kê một dòng trong đơn.");
        }
        var store = stalls.getMedicineStore();
        for (Medicine item : medicines.stream().sorted(Comparator.comparing(Medicine::supplyId)).toList()) {
            var supply = supplies.getActiveSupply(item.supplyId(), SupplyCategory.MEDICINE);
            int perDay = item.dosesPerDay() == null ? 1 : item.dosesPerDay();
            var doses = java.math.BigDecimal.valueOf((long) perDay * item.durationDays());
            var dose = item.doseQuantity() != null ? item.doseQuantity()
                    : item.quantity().divide(doses, 2, RoundingMode.HALF_UP);
            if (dose.multiply(doses).compareTo(item.quantity()) > 0) {
                throw ApiException.badRequest("Tổng lượng thuốc " + supply.getName() + " không đủ cho "
                        + perDay + " liều/ngày trong " + item.durationDays() + " ngày.");
            }
            var start = exam.getExamDate().toLocalDate();
            // Kê đơn hôm nay: giờ uống đã qua dời sang cuối đợt, ngựa vẫn uống đủ số liều đã cấp.
            int skipped = start.equals(java.time.LocalDate.now())
                    ? CareTaskService.passedDoses(perDay, java.time.LocalTime.now()) : 0;
            var line = Prescription.builder().record(exam).supply(supply).quantity(item.quantity())
                    .dosage(item.dosage().strip()).durationDays(item.durationDays()).instructions(item.instructions())
                    .dosesPerDay(perDay).doseQuantity(dose).startDate(start).skippedDoses(skipped)
                    .endDate(CareTaskService.lastDoseDate(start, perDay, item.durationDays(), skipped)).build();
            entityManager.persist(line);
            exam.getMedicines().add(line);
            supplies.move(supply, store, item.quantity().negate(), SupplyTxType.PRESCRIPTION, exam.getHorse(),
                    exam.getVet(), supply.getUnitPrice(), "PRESCRIPTION", line.getId(), "Kê đơn theo bệnh án " + exam.getId());
            var amount = item.quantity().multiply(supply.getUnitPrice()).setScale(0, RoundingMode.HALF_UP);
            costs.record(exam.getHorse(), CostCategory.MEDICAL, amount, "PRESCRIPTION", line.getId(),
                    "Thuốc " + supply.getName(), exam.getExamDate().toLocalDate());
            careTasks.addTodayDoses(line); // BR-21: các liều còn lại của hôm nay thành việc cho Groom
        }
    }
}
