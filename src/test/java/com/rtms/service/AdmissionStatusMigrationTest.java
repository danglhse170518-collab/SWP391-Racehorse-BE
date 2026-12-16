package com.rtms.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AdmissionStatusMigrationTest {
    @Test
    void normalizesOnlyPendingExaminedDossiersAndKeepsTheExamDecision() throws IOException {
        // Mô phỏng cột varchar của DB cũ cho phép lưu EXAMINED.
        try (var source = new SingleConnectionDataSource("jdbc:h2:mem:admission_v15;MODE=MySQL", "sa", "", true)) {
            var db = new JdbcTemplate(source);
            db.execute("""
                    create table horses (id bigint, registration_status varchar(20), life_status varchar(20),
                        admitted_at date, stall_id int, deleted boolean)
                    """);
            db.execute("create table medical_records (id bigint, horse_id bigint, exam_type varchar(20), approved_for_admission boolean)");
            db.execute("""
                    create table horse_admissions (id bigint, horse_id bigint, status varchar(20),
                        decided_at timestamp, cancelled_at timestamp, papers_checked boolean, arrival_date date, exam_record_id bigint)
                    """);
            db.update("""
                    insert into horses values (1,'SUBMITTED','PENDING_ADMISSION',null,null,false),
                        (2,'APPROVED','ACTIVE',current_date,3,false)
                    """);
            db.update("insert into medical_records values (10,1,'ADMISSION',false), (11,2,'ADMISSION',true)");
            db.update("""
                    insert into horse_admissions values
                        (1,1,'EXAMINED',null,null,true,current_date,10),
                        (2,1,'EXAMINED',current_timestamp,null,true,current_date,10),
                        (3,1,'EXAMINED',null,current_timestamp,true,current_date,10),
                        (4,1,'EXAMINED',null,null,true,current_date,11),
                        (5,2,'EXAMINED',null,null,true,current_date,11),
                        (6,1,'REJECTED',null,null,true,current_date,10)
                    """);

            String sql = Files.readString(Path.of("database/mysql/V15__normalize_examined_admissions.sql"));
            assertThat(db.update(sql)).isEqualTo(1);
            assertThat(db.update(sql)).isZero();
            assertThat(db.queryForList("select status from horse_admissions order by id", String.class))
                    .containsExactly("SCHEDULED", "EXAMINED", "EXAMINED", "EXAMINED", "EXAMINED", "REJECTED");
            assertThat(db.queryForObject("select approved_for_admission from medical_records where id=10",
                    Boolean.class)).isFalse();
        }
    }
}
