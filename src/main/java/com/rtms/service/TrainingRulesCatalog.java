package com.rtms.service;

import com.rtms.dto.response.TrainingRulesResponse;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.WorkoutType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/** Công bố các giá trị luật huấn luyện; đọc đúng hằng số và cấu hình mà TrainingRules đang dùng. */
@Component
@RequiredArgsConstructor
public class TrainingRulesCatalog {

    private final TrainingSettings settings;

    public TrainingRulesResponse current() {
        return new TrainingRulesResponse(
                new TrainingRulesResponse.Range(TrainingRules.MIN_DISTANCE_M, TrainingRules.MAX_DISTANCE_M),
                Arrays.stream(ShiftType.values()).map(s -> new TrainingRulesResponse.Shift(s.name(), s.start(), s.end())).toList(),
                settings.minAgeHeavyYears(), TrainingRules.MIN_HOURS_BETWEEN_HEAVY,
                new TrainingRulesResponse.MixWarning(TrainingRules.MIN_SESSIONS_FOR_MIX_WARNING, TrainingRules.MIX_TOLERANCE_POINTS),
                Arrays.stream(WorkoutType.values()).map(Enum::name).toList(),
                settings.startEarlyMinutes(), TrainingRules.MAX_RUNS_PER_SESSION);
    }
}
