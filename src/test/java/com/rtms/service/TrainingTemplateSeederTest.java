package com.rtms.service;

import com.rtms.entity.TrainingPlanTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;

import static org.assertj.core.api.Assertions.assertThat;

/** Seeder chỉ nạp 5 mẫu khi bảng trống, không tạo lại theo tên khi khởi động lại. */
class TrainingTemplateSeederTest extends TrainingTestBase {

    @Autowired TrainingTemplateSeeder seeder;

    @Test
    void restartAfterRenameDoesNotAddTemplates() throws Exception {
        long before = templates.count();
        assertThat(before).isEqualTo(5);
        TrainingPlanTemplate t = templates.findAll().get(0);
        String oldName = t.getName();
        t.setName("Tên đã đổi");
        templates.saveAndFlush(t);
        seeder.run(new DefaultApplicationArguments());
        assertThat(templates.count()).isEqualTo(5);
        assertThat(templates.findByName("Tên đã đổi")).isPresent();
        assertThat(templates.findByName(oldName)).isEmpty();
    }

    @Test
    void restartAfterDeleteDoesNotRecreate() throws Exception {
        templates.delete(templates.findAll().get(0));
        templates.flush();
        seeder.run(new DefaultApplicationArguments());
        assertThat(templates.count()).isEqualTo(4);
    }

    @Test
    void emptyTableIsSeededOnceWithFiveSystemDefaults() throws Exception {
        templates.findAll().forEach(t -> {
            try { templates.delete(t); } catch (Exception ignored) { }
        });
        templates.flush();
        assertThat(templates.count()).isZero();
        seeder.run(new DefaultApplicationArguments());
        assertThat(templates.count()).isEqualTo(5);
        assertThat(templates.findAll()).allMatch(TrainingPlanTemplate::isSystemDefault);
        seeder.run(new DefaultApplicationArguments());
        assertThat(templates.count()).isEqualTo(5);
    }
}
