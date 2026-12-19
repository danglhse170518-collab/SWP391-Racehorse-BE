package com.rtms.dto.response;

import java.util.Map;

/** Cảnh báo mềm có cấu trúc, đi cùng chuỗi trong warnings cùng thứ tự: mã cố định và dữ liệu đã dùng để tính. */
public record WarningDetail(String code, Map<String, Object> data) { }
