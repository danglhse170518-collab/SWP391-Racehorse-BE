package com.rtms.service;

import com.rtms.dto.response.IncidentResponse;
import com.rtms.exception.ApiException;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.enums.RoleCode;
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

    @Autowired com.rtms.repository.VetShiftRepository vetShifts;

    /** Các test này giả định chưa có ai trực ca; xoá ca trực mà test khác (không rollback) có thể để lại cho hôm nay. */
    @BeforeEach
    void noVetOnDuty() {
        vetShifts.deleteAll();
    }

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired IncidentService service;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean VetDutyService duty;
    @MockitoBean CloudinaryService cloudinary;

    @Autowired HorseTreatmentService treatment;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
    @Autowired VetTimetableService timetable;

    @Test
    void dutyDoctorHandsBackTreatmentToPrimary() throws Exception {
        var other = user("duty@flow3.test", RoleCode.VETERINARIAN);
        var id = report(IncidentType.LAMENESS, "Đi khập khiễng", 1).id();
        assertThat(service.get(auth(vet), id).canAcknowledge()).isFalse();
        assertThatThrownBy(() -> service.acknowledge(auth(other), id))
                .satisfies(error -> assertThat(statusOf(error)).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.close(auth(vet), id, "Không trực"))
                .satisfies(error -> assertThat(statusOf(error)).isEqualTo(HttpStatus.FORBIDDEN));
        assignMorningDuty(other);
        assertThat(service.get(auth(vet), id).canAcknowledge()).isFalse();
        assertThat(service.get(auth(other), id).canAcknowledge()).isTrue();
        assertThat(service.acknowledge(auth(other), id).canAcknowledge()).isFalse();
        var due = java.time.LocalDate.now().plusWeeks(1).with(java.time.DayOfWeek.MONDAY);
        var request = json.readValue("""
                {"symptoms":"Đi khập khiễng","diagnosis":"Đau chân","healthStatus":"MONITORING",
                "prescription":"Đơn mẫu","followUpDate":"%s"}
                """.formatted(due), TreatmentExamRequest.class);
        var exam = treatment.examineIncident(id, auth(other), request).exam();
        assertThat(exam.vetId()).isEqualTo(other.getId());
        assertThat(horse.getVet().getId()).isEqualTo(vet.getId());
        assertThat(titlesOf(vet)).containsOnlyOnce("Bàn giao theo dõi sau khám sự cố");
        assertThat(titlesOf(other)).doesNotContain("Bàn giao theo dõi sau khám sự cố");
        for (var day : java.util.List.of(due.minusWeeks(1), due)) {
            var week = timetable.week(day, null, auth(vet));
            assertThat(week.dailyChecks()).noneMatch(c -> c.horseId().equals(horse.getId()));
            assertThat(week.patients()).noneMatch(p -> p.id().equals(horse.getId()));
            assertThat(week.slots().stream().flatMap(s -> s.tasks().stream()))
                    .noneMatch(t -> t.type().equals("PRIMARY_CARE") && t.horse().id().equals(horse.getId()));
        }
        assertThat(timetable.week(due, null, auth(vet)).slots().stream().flatMap(s -> s.tasks().stream()))
                .anyMatch(t -> t.type().equals("FOLLOW_UP") && exam.id().equals(t.sourceId()));
        // The primary doctor can complete this appointment once it is due.
        medicalRecords.findById(exam.id()).orElseThrow().setFollowUpDate(TODAY);
        treatment.record(horse.getId(), auth(vet), json.readValue("""
                {"diagnosis":"Theo dõi thêm","recovered":false,"followUpDate":"%s"}
                """.formatted(due), TreatmentExamRequest.class));
        assertThat(timetable.week(due, null, auth(vet)).dailyChecks()).isEmpty();
        assertThat(timetable.week(due, null, auth(vet)).slots().stream().flatMap(s -> s.tasks().stream()))
                .anyMatch(t -> t.type().equals("FOLLOW_UP") && t.horse().id().equals(horse.getId()));
        var recovery = json.readValue("""
                {"diagnosis":"Đã hồi phục","recovered":true}
                """, TreatmentExamRequest.class);
        assertThatThrownBy(() -> treatment.record(horse.getId(), auth(other), recovery))
                .hasMessageContaining("phụ trách");
        assertThatThrownBy(() -> treatment.record(horse.getId(), auth(vet), recovery))
                .hasMessageContaining("Chưa đến");
        var next = report(IncidentType.LAMENESS, "Đau trở lại", 1).id();
        service.acknowledge(auth(other), next);
        assertThat(treatment.examineIncident(next, auth(other), request).exam().vetId()).isEqualTo(other.getId());
    }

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
    void urgentIncidentGoesToDutyVetOnly() {
        var responder = user("responder@flow3.test", RoleCode.VETERINARIAN);
        org.mockito.Mockito.doReturn(responder).when(duty).onCall(any(), any());
        IncidentResponse r = report(IncidentType.COLIC_SIGNS, "Ngựa nằm lăn, đổ mồ hôi", 2);

        assertThat(r.urgent()).isTrue();
        assertThat(r.status()).isEqualTo("OPEN");
        assertThat(r.photos()).hasSize(2).allMatch(u -> u.startsWith("https://res.cloudinary.com/"));
        assertThat(titlesOf(vet)).isEmpty();
        assertThat(titlesOf(responder)).contains("Sự cố KHẨN: Dấu hiệu đau bụng - " + horse.getName());
        assertThat(report(IncidentType.HOOF_SCRATCH, null, 1).urgent()).isFalse();
    }

    @Test
    void horseWithoutDutyVetNotifiesManagerOnly() {
        horse.setVet(null);
        report(IncidentType.FEVER, "39,5 độ", 1);
        assertThat(titlesOf(vet)).isEmpty();
        assertThat(titlesOf(manager)).contains("Chưa có bác sĩ trực " + horse.getName());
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

        assignMorningDuty(vet);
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
