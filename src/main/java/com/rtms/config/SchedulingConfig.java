package com.rtms.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Chỉ máy phụ trách các công việc định kỳ mới bật lịch chạy trên DB dùng chung. */
@Configuration(proxyBeanMethods = false)
@Profile("!shared-db")
@EnableScheduling
public class SchedulingConfig {
}
