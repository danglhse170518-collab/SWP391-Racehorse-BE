package com.rtms.dto.response;

import com.rtms.entity.Horse;

import java.util.List;

/** Ngựa Groom đang chăm: ngựa chính và ngựa trực thay hôm nay; vượt giới hạn thì Manager cần phân lại. */
public record GroomWorkloadResponse(Long groomId, String groomName, String email, boolean active, boolean onLeave,
                                    List<HorseBrief> primaryHorses, List<HorseBrief> coveringToday, int total,
                                    int limit, boolean overLimit) {
    public record HorseBrief(Long id, String code, String name, String stallCode) {
        public static HorseBrief from(Horse h) {
            return new HorseBrief(h.getId(), h.getCode(), h.getName(), h.getStall() == null ? null : h.getStall().getCode());
        }
    }
}
