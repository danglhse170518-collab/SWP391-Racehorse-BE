package com.rtms.service;

import com.rtms.entity.PreventiveCareTemplate;
import com.rtms.entity.PreventiveCareTemplate.DoseRule;
import com.rtms.entity.PreventiveCareTemplate.Vaccine;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.PreventiveCareTemplateRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PreventiveCareTemplateService {
    private final PreventiveCareTemplateRepository templates;
    private final RoleRepository roles;
    private final UserRepository users;
    private final AuditLogService audit;

    public record VaccineRequest(@NotNull Vaccine vaccine,
                                 @NotNull @Positive @Max(3650) Integer firstAfterDays,
                                 @NotNull @Positive Integer primaryDoses,
                                 @Positive @Max(3650) Integer doseIntervalDays,
                                 @NotNull @Positive @Max(3650) Integer boosterEveryDays) {}
    public record TemplateRequest(@NotNull @Positive @Max(3650) Integer dewormingEveryDays,
                                  @NotNull List<@NotNull @Valid VaccineRequest> vaccines) {}
    public record VaccineOption(Vaccine code, String name) {}
    public record TemplateView(boolean configured, Long templateId, LocalDateTime createdAt, Long createdBy,
                               int hoofEveryDays, Integer dewormingEveryDays,
                               List<VaccineOption> availableVaccines, List<VaccineRequest> vaccines) {}

    private static final List<VaccineOption> OPTIONS = Arrays.stream(Vaccine.values())
            .map(v -> new VaccineOption(v, v.getLabel())).toList();

    @Transactional(readOnly = true)
    public TemplateView current() {
        return templates.findFirstByOrderByIdDesc().map(this::view)
                .orElseGet(() -> new TemplateView(false, null, null, null, 1, null, OPTIONS, List.of()));
    }

    @Transactional
    public TemplateView save(TemplateRequest request, Long vetId) {
        var rules = new EnumMap<Vaccine, DoseRule>(Vaccine.class);
        for (var entry : request.vaccines()) {
            if (rules.containsKey(entry.vaccine())) {
                throw ApiException.badRequest("Vắc-xin bị lặp trong mẫu: " + entry.vaccine().getLabel() + ".");
            }
            if (entry.primaryDoses() > 1 && entry.doseIntervalDays() == null) {
                throw ApiException.badRequest("Cần nhập khoảng cách giữa các mũi cho " + entry.vaccine().getLabel() + ".");
            }
            rules.put(entry.vaccine(), new DoseRule(entry.firstAfterDays(), entry.primaryDoses(),
                    entry.primaryDoses() == 1 ? null : entry.doseIntervalDays(), entry.boosterEveryDays()));
        }
        // Tuần tự hóa các lần lưu của nhiều bác sĩ để thứ tự phiên bản trùng thứ tự commit.
        roles.lockByCode(RoleCode.VETERINARIAN).orElseThrow();
        var template = templates.save(new PreventiveCareTemplate(LocalDateTime.now(PreventiveCareService.ZONE),
                vetId, request.dewormingEveryDays(), rules));
        audit.log(users.getReferenceById(vetId), "CREATE", "PreventiveCareTemplate", template.getId(),
                "Lưu mẫu chăm sóc dự phòng cho ngựa nhập chuồng sau thời điểm này.");
        return view(template);
    }

    private TemplateView view(PreventiveCareTemplate template) {
        var entries = template.getVaccines().entrySet().stream().map(e -> {
            DoseRule rule = e.getValue();
            return new VaccineRequest(e.getKey(), rule.getFirstAfterDays(), rule.getPrimaryDoses(),
                    rule.getDoseIntervalDays(), rule.getBoosterEveryDays());
        }).toList();
        return new TemplateView(true, template.getId(), template.getCreatedAt(), template.getCreatedBy(), 1,
                template.getDewormingEveryDays(), OPTIONS, entries);
    }
}
