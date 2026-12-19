package com.rtms.controller;

import com.rtms.dto.response.TrainingRulesResponse;
import com.rtms.service.TrainingRulesCatalog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Training rules")
@RestController
@RequiredArgsConstructor
public class TrainingRulesController {

    private final TrainingRulesCatalog catalog;

    @Operation(summary = "Các giá trị luật huấn luyện đang áp dụng (cự ly, ca, tuổi tập Nặng, ngưỡng cảnh báo tỷ lệ, loại bài)",
            description = "Chỉ đọc, mọi người dùng đã đăng nhập. Giá trị lấy từ đúng nơi các luật đang kiểm tra.")
    @GetMapping("/api/training/rules")
    @PreAuthorize("isAuthenticated()")
    public TrainingRulesResponse rules() {
        return catalog.current();
    }
}
