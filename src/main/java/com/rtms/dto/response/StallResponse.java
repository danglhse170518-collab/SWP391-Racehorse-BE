package com.rtms.dto.response;

import com.rtms.entity.Stall;

public record StallResponse(Integer id, String code, String areaName, Long groomId, String groomName) {

    public static StallResponse from(Stall s) {
        return new StallResponse(s.getId(), s.getCode(), s.getArea().getName(),
                s.getGroom() == null ? null : s.getGroom().getId(),
                s.getGroom() == null ? null : s.getGroom().getFullName());
    }
}
