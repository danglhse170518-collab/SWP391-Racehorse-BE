package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.VitalSign;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.VitalSignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Flow 02: cân nặng hiện tại và các lần cân gần nhất của một ngựa (chỉ đọc). Gộp lần cân từ khám bệnh và từ chỉ số
 * sau buổi tập; chưa có lần nào thì dùng cân nặng lúc nhập trại. Chỉ để hiển thị, không dùng để chặn hay cảnh báo.
 */
@Service
@RequiredArgsConstructor
public class HorseWeightService {

    static final int HISTORY_SIZE = 5;

    /** Nguồn của một lần cân. */
    public enum Source {
        VITAL_SIGN("Chỉ số sau buổi tập"),
        MEDICAL_EXAM("Khám bệnh"),
        ADMISSION("Nhập trại");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Reading(LocalDate date, BigDecimal weightKg, Source source) {
    }

    /**
     * @param history   tối đa 5 lần cân, mới nhất trước (rỗng nếu ngựa chưa có cân nặng nào)
     * @param changeKg  chênh lệch giữa hai lần cân mới nhất (null nếu chưa đủ hai lần)
     * @param changePct chênh lệch theo phần trăm so với lần cân trước đó (null nếu chưa đủ hai lần)
     */
    public record Summary(List<Reading> history, BigDecimal changeKg, BigDecimal changePct) {
        public Reading current() {
            return history.isEmpty() ? null : history.get(0);
        }
    }

    private final MedicalRecordRepository medicalRecords;
    private final VitalSignRepository vitalSigns;

    @Transactional(readOnly = true)
    public Summary summary(Horse horse) {
        PageRequest page = PageRequest.of(0, HISTORY_SIZE);
        return merge(horse, vitalSigns.findWeighedByHorse(horse.getId(), page), page);
    }

    /** Như {@link #summary} nhưng chỉ dùng cân sau buổi tập đã được HLV đánh giá (chủ ngựa); chênh lệch tính trên danh sách đã lọc. */
    @Transactional(readOnly = true)
    public Summary summaryForOwner(Horse horse) {
        PageRequest page = PageRequest.of(0, HISTORY_SIZE);
        return merge(horse, vitalSigns.findWeighedOfEvaluatedByHorse(horse.getId(), page), page);
    }

    private Summary merge(Horse horse, List<VitalSign> weighedVitals, PageRequest page) {
        List<Reading> all = new ArrayList<>();
        // Chỉ số sau buổi tập xếp trước để cùng ngày thì được coi là mới hơn (sắp xếp bên dưới ổn định).
        for (VitalSign v : weighedVitals) {
            all.add(new Reading(v.getRecordedAt().toLocalDate(), v.getWeightKg(), Source.VITAL_SIGN));
        }
        for (MedicalRecord m : medicalRecords
                .findByHorse_IdAndWeightKgIsNotNullOrderByExamDateDescIdDesc(horse.getId(), page).getContent()) {
            all.add(new Reading(m.getExamDate().toLocalDate(), m.getWeightKg(), Source.MEDICAL_EXAM));
        }
        all.sort(Comparator.comparing(Reading::date, Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
        List<Reading> history = new ArrayList<>(all.subList(0, Math.min(HISTORY_SIZE, all.size())));

        if (history.isEmpty() && horse.getWeightKg() != null) {
            history.add(new Reading(horse.getAdmittedAt(), horse.getWeightKg(), Source.ADMISSION));
        }
        if (history.size() < 2) return new Summary(List.copyOf(history), null, null);

        BigDecimal latest = history.get(0).weightKg();
        BigDecimal previous = history.get(1).weightKg();
        BigDecimal change = latest.subtract(previous).setScale(1, RoundingMode.HALF_UP);
        BigDecimal pct = previous.signum() == 0 ? null
                : latest.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous, 1, RoundingMode.HALF_UP);
        return new Summary(List.copyOf(history), change, pct);
    }
}
