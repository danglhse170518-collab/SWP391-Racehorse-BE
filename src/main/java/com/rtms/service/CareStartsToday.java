package com.rtms.service;

import com.rtms.entity.Horse;

/** Ngựa vừa vào chuồng: cần việc dọn chuồng ngay hôm nay nếu chưa qua giờ, không chờ 00:05 hôm sau. */
public record CareStartsToday(Horse horse) {}
