package com.rtms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Một con số cấu hình (system_settings, V1). Các *Settings đọc bảng bằng JdbcTemplate; entity này để Hibernate tạo bảng
 * khi database chưa có (ddl-auto), nhờ đó Club Manager luôn lưu được giá gói.
 */
@Entity
@Table(name = "system_settings")
@Getter
@Setter
@NoArgsConstructor
public class SystemSetting {

    @Id
    @Column(name = "setting_key", length = 100)
    private String key;

    @Column(name = "setting_value", nullable = false)
    private String value;

    @Column(name = "description")
    private String description;
}
