package com.rtms.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/** Đồng hồ theo giờ Việt Nam cho mọi luật theo ngày của Flow 02; test thay bằng Clock cố định. */
@Configuration
public class ClockConfig {

    public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    @Bean
    public Clock clock() {
        return Clock.system(VIETNAM);
    }
}
