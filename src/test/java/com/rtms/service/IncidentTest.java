package com.rtms.service;

import com.rtms.dto.response.IncidentResponse;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.IncidentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** BR-24: Groom báo sự cố kèm 1-5 ảnh, bác sĩ được báo ngay (khẩn với đau bụng, sốt), nhận xử lý rồi đóng. */
class IncidentTest extends TrainingTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired IncidentService service;
    @MockitoBean CloudinaryService cloudinary;

    @BeforeEach
    void fakeCloudinary() {
        when(cloudinary.upload(any(), eq(true))).thenAnswer(inv -> new CloudinaryService.Asset(
                "https://res.cloudinary.com/test/image/upload/i" + SEQ.incrementAndGet() + ".jpg", "rtms/i" + SEQ.get(), "image"));
    }

    private static MultipartFile jpg() {
        return new MockMultipartFile("photos", "a.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
    }

    private IncidentResponse report(IncidentType type, String text, int photos) {
        return service.report(auth(groom), horse.getId(), type, text, Collections.nCopies(photos, jpg()));
    }

    @Test
    void urgentIncidentGoesToResponsibleVetAtOnce() {
        IncidentResponse r = report(IncidentType.COLIC_SIGNS, "Ngựa nằm lăn, đổ mồ hôi", 2);

        assertThat(r.urgent()).isTrue();
        assertThat(r.status()).isEqualTo("OPEN");
        assertThat(r.photos()).hasSize(2).allMatch(u -> u.startsWith("https://res.cloudinary.com/"));
        assertThat(titlesOf(vet)).contains("Sự cố KHẨN: Dấu hiệu đau bụng - " + horse.getName());
        assertThat(report(IncidentType.HOOF_SCRATCH, null, 1).urgent()).isFalse();
    }

    @Test
    void horseWithoutResponsibleVetNotifiesEveryVet() {
        horse.setVet(null);
        report(IncidentType.FEVER, "39,5 độ", 1);
        assertThat(titlesOf(vet)).contains("Sự cố KHẨN: Sốt - " + horse.getName());
    }

    @Test
    void photosTypeDescriptionAndStallAreChecked() {
        assertThatThrownBy(() -> report(IncidentType.FEVER, null, 0))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> report(IncidentType.FEVER, null, 6))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.report(auth(groom), horse.getId(), IncidentType.FEVER, null,
                List.of(new MockMultipartFile("photos", "a.gif", "image/gif", new byte[]{1}))))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.report(auth(groom), horse.getId(), IncidentType.FEVER, null,
                List.of(new MockMultipartFile("photos", "big.jpg", "image/jpeg", new byte[5 * 1024 * 1024 + 1]))))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> report(IncidentType.OTHER, " ", 1))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.report(auth(otherGroom), horse.getId(), IncidentType.FEVER, null, List.of(jpg())))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void inboxShowsUrgentFirstAndGroomsOnlyTheirOwnHorses() {
        IncidentResponse normal = report(IncidentType.OFF_FEED, "Bỏ nửa bữa sáng", 1);
        IncidentResponse urgent = report(IncidentType.FEVER, "39 độ", 1);

        var inbox = service.list(auth(vet), null, horse.getId(), null, 0, 20).items();
        assertThat(inbox).extracting(IncidentResponse::id).containsExactly(urgent.id(), normal.id());
        assertThat(service.list(auth(groom), null, null, null, 0, 20).items()).hasSize(2);
        assertThat(service.list(auth(otherGroom), null, null, null, 0, 20).items()).isEmpty();
        assertThatThrownBy(() -> service.get(auth(otherGroom), urgent.id()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void vetAcknowledgesThenClosesAndGroomIsTold() {
        IncidentResponse r = report(IncidentType.LAMENESS, "Đi khập khiễng chân sau", 1);

        assertThat(service.acknowledge(auth(vet), r.id()).status()).isEqualTo("IN_PROGRESS");
        assertThat(titlesOf(groom)).contains("Bác sĩ đã nhận xử lý sự cố");
        assertThatThrownBy(() -> service.acknowledge(auth(vet), r.id()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        var closed = service.close(auth(vet), r.id(), "Đã khám, nghỉ tập 3 ngày");
        assertThat(closed.status()).isEqualTo(IncidentStatus.CLOSED.name());
        assertThat(closed.handlingNote()).isEqualTo("Đã khám, nghỉ tập 3 ngày");
        assertThat(titlesOf(groom)).contains("Sự cố đã được xử lý");
        assertThatThrownBy(() -> service.close(auth(vet), r.id(), "x"))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(service.list(auth(vet), null, horse.getId(), null, 0, 20).items().get(0).status()).isEqualTo("CLOSED");
    }
}
