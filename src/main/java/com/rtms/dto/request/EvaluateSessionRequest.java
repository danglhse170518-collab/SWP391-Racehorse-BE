package com.rtms.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Head Trainer đánh giá buổi tập đã xong trong 48 giờ: điểm 1-5, nhận xét, link video (BR-18). */
public record EvaluateSessionRequest(
        @NotNull(message = "Vui lòng chọn điểm đánh giá.")
        @Min(value = 1, message = "Điểm đánh giá từ 1 đến 5.")
        @Max(value = 5, message = "Điểm đánh giá từ 1 đến 5.") Integer rating,
        @Size(max = 1000, message = "Nhận xét tối đa 1000 ký tự.") String comment,
        @Size(max = 10, message = "Tối đa 10 link video.") List<@NotBlank(message = "Link video không được để trống.")
        @Size(max = 500, message = "Link video tối đa 500 ký tự.")
        @Pattern(regexp = "(?i)^https?://\\S+$", message = "Link video phải bắt đầu bằng http:// hoặc https://.") String> videoUrls
) {}
