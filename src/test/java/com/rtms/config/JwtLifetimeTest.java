package com.rtms.config;

import com.rtms.config.security.JwtService;
import com.rtms.entity.Permission;
import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Phiên đăng nhập cố định 24 giờ (auth-session-lifetime): mặc định 1440 phút, hết hạn thì token bị từ chối. */
class JwtLifetimeTest {

    private static final String SECRET = "cnRtcy10ZXN0LXNlY3JldC1rZXktZm9yLXVuaXQtdGVzdHMtb25seS0xMjM0NTY3ODkwYWJj";

    private static User user() {
        Role role = new Role();
        role.setCode(RoleCode.HEAD_TRAINER);
        role.setPermissions(Set.<Permission>of());
        User u = User.builder().email("a@b.c").role(role).build();
        u.setId(7L);
        return u;
    }

    private static JwtService service(long minutes) {
        return new JwtService(new AppProperties(new AppProperties.Jwt(SECRET, minutes), null, null, null, null, null, null));
    }

    @Test
    void defaultLifetimeInMainConfigIs1440Minutes() {
        var yaml = new YamlPropertiesFactoryBean();
        // Test resources override application.yml, so read the main file straight from disk.
        yaml.setResources(new org.springframework.core.io.FileSystemResource("src/main/resources/application.yml"));
        assertThat(yaml.getObject().getProperty("app.jwt.expiration-minutes")).isEqualTo("${JWT_EXPIRATION_MINUTES:1440}");
    }

    @Test
    void tokenExpires24HoursAfterLogin() {
        Instant before = Instant.now();
        var issued = service(1440).issue(user());
        assertThat(Duration.between(before, issued.expiresAt())).isBetween(Duration.ofHours(24), Duration.ofHours(24).plusSeconds(5));
        assertThat(service(1440).parse(issued.value())).isPresent();
    }

    @Test
    void expiredTokenIsRejected() {
        var issued = service(0).issue(user());
        assertThat(service(0).parse(issued.value())).isEmpty();
    }
}
