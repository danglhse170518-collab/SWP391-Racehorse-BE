package com.rtms.service;

import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** BR-32: cảnh báo, khoá huấn luyện, sự cố, phê duyệt và nhắc việc được gửi kèm email; thông báo thường thì không. */
@SpringBootTest
@Transactional
class NotificationEmailTest {

    @Autowired NotificationService notifications;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @MockitoBean EmailService emailService;

    private User user(String email) {
        return users.save(User.builder().role(roles.findByCode(RoleCode.VETERINARIAN).orElseThrow()).fullName("Vet")
                .email(email).phone(String.format("077%07d", Math.abs(email.hashCode()) % 10_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    @Test
    void importantNotificationsAreAlsoEmailed() {
        User vet = user("vet.mail@example.com");
        notifications.notify(vet, "Sự cố KHẨN: Sốt - Gió Bắc", "39,5 độ", "/vet/incidents/1");
        verify(emailService).send(eq("vet.mail@example.com"), eq("[RTMS] Sự cố KHẨN: Sốt - Gió Bắc"), contains("39,5 độ"));

        notifications.notify(vet, "Giáo án của Gió Bắc sắp hết hạn", "Còn 3 ngày", "/training");
        verify(emailService).send(eq("vet.mail@example.com"), eq("[RTMS] Giáo án của Gió Bắc sắp hết hạn"), anyString());
    }

    @Test
    void ordinaryNotificationsAndDemoAddressesAreNotEmailed() {
        User vet = user("vet2.mail@example.com");
        notifications.notify(vet, "Bạn được giao thêm việc", "Cho ăn bữa sáng", "/groom/care-tasks");
        User demo = user("someone@rtms.local");
        notifications.notify(demo, "Cảnh báo chỉ số vượt ngưỡng", "Nhịp tim 230", "/training/alerts");
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void titleRulesCoverEveryCategoryOfBr32() {
        assertThat(NotificationService.shouldEmail("Cảnh báo chỉ số vượt ngưỡng")).isTrue();
        assertThat(NotificationService.shouldEmail("Ngựa bị khóa huấn luyện")).isTrue();
        assertThat(NotificationService.shouldEmail("Phiếu yêu cầu bị từ chối")).isTrue();
        assertThat(NotificationService.shouldEmail("Ngựa Sao Mai được đăng ký giải Cúp Xuân")).isTrue();
        assertThat(NotificationService.shouldEmail("Việc chăm sóc quá hạn")).isTrue();
        assertThat(NotificationService.shouldEmail("Việc mới: Tắm ngựa")).isFalse();
        assertThat(NotificationService.shouldEmail(null)).isFalse();
    }
}
