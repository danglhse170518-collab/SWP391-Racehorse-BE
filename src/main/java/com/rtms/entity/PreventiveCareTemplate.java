package com.rtms.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;

/** Mỗi lần lưu tạo một phiên bản mới. Lịch đã phát sinh luôn tham chiếu phiên bản ban đầu. */
@Entity
@Table(name = "preventive_care_templates")
@Immutable
@BatchSize(size = 50)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PreventiveCareTemplate {
    @Getter
    public enum Vaccine {
        TETANUS("Uốn ván"),
        EQUINE_FLU("Cúm ngựa"),
        EHV_1_4("Herpesvirus (EHV-1/4)"),
        RABIES("Dại"),
        ENCEPHALITIS_WEST_NILE("Viêm não ngựa / West Nile");

        private final String label;
        Vaccine(String label) { this.label = label; }
    }

    @Embeddable
    @Getter
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    public static class DoseRule {
        @Column(name = "first_after_days", nullable = false)
        private int firstAfterDays;
        @Column(name = "primary_doses", nullable = false)
        private int primaryDoses;
        @Column(name = "dose_interval_days")
        private Integer doseIntervalDays;
        @Column(name = "booster_every_days", nullable = false)
        private int boosterEveryDays;

        public int daysAfter(int doseNumber) {
            return doseNumber < primaryDoses ? doseIntervalDays : boosterEveryDays;
        }
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "deworming_every_days", nullable = false)
    private int dewormingEveryDays;

    @ElementCollection
    @CollectionTable(name = "preventive_vaccine_rules", joinColumns = @JoinColumn(name = "template_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "vaccine", length = 40)
    @Immutable
    @BatchSize(size = 50)
    private Map<Vaccine, DoseRule> vaccines = new EnumMap<>(Vaccine.class);

    public PreventiveCareTemplate(LocalDateTime createdAt, Long createdBy, int dewormingEveryDays,
                                  Map<Vaccine, DoseRule> vaccines) {
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.dewormingEveryDays = dewormingEveryDays;
        this.vaccines.putAll(vaccines);
    }
}
