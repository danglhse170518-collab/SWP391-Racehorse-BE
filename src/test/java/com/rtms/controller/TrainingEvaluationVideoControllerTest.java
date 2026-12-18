package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.service.CloudinaryService;
import com.rtms.service.FakeCloudinaryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.rtms.service.VideoTestFiles.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Đánh giá buổi tập kèm video (spec training-evaluation-video), CloudinaryService là bản giả ghi lại up/xoá. */
@Import(FakeCloudinaryService.Config.class)
class TrainingEvaluationVideoControllerTest extends TrainingControllerTestBase {

    @Autowired FakeCloudinaryService cloud;

    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        cloud.reset();
        plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(5), TODAY.plusDays(30));
    }

    private TrainingSession done(long completedHoursAgo) {
        TrainingSession s = session(plan, TODAY, LocalTime.of(8, 0), 1400, SessionIntensity.MEDIUM, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(completedHoursAgo));
        return sessions.save(s);
    }

    private MockMultipartHttpServletRequestBuilder eval(long id, com.rtms.entity.User who, String rating, String comment,
                                                        MockMultipartFile... files) {
        MockMultipartHttpServletRequestBuilder b = multipart("/api/training-sessions/{id}/evaluate", id);
        for (var f : files) b.file(f);
        if (rating != null) b.param("rating", rating);
        if (comment != null) b.param("comment", comment);
        b.with(as(who));
        return b;
    }

    private void assertNothingStored(TrainingSession s) {
        assertThat(cloud.uploaded()).isEmpty();
        TrainingSession fresh = sessions.findById(s.getId()).orElseThrow();
        assertThat(fresh.getEvaluatedAt()).isNull();
        assertThat(fresh.getVideos()).isEmpty();
    }

    // ---- JSON giữ nguyên --------------------------------------------------------------------------------

    @Test
    void jsonWithoutVideoEvaluatesWithEmptyVideoUrls() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", s.getId()).with(as(trainer)),
                        Map.of("rating", 4, "comment", "Tốt")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.videoUrls.length()").value(0));
        assertThat(cloud.uploaded()).isEmpty();
    }

    @Test
    void jsonLegacyLinksAreStillSaved() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", s.getId()).with(as(trainer)),
                        Map.of("rating", 4, "videoUrls", List.of("https://v.test/a", "http://v.test/b"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.videoUrls[0]").value("https://v.test/a"))
                .andExpect(jsonPath("$.videoUrls[1]").value("http://v.test/b"));
    }

    // ---- multipart thành công --------------------------------------------------------------------------

    @Test
    void oneVideoIsStoredAndReturnedAsAbsoluteHttpsUrl() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "5", "Rất tốt", mp4("a.mp4")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.trainerComment").value("Rất tốt"))
                .andExpect(jsonPath("$.evaluatedAt").isNotEmpty())
                .andExpect(jsonPath("$.videoUrls.length()").value(1))
                .andExpect(jsonPath("$.videoUrls[0]").value(cloud.uploaded().get(0).url()));
        assertThat(cloud.uploaded()).hasSize(1);
        assertThat(cloud.uploaded().get(0).resourceType()).isEqualTo("video");
        assertThat(cloud.deleted()).isEmpty();
    }

    @Test
    void twoVideosKeepTheUploadOrderInResponseAndLaterReads() throws Exception {
        TrainingSession s = done(2);
        MvcResult r = mvc.perform(eval(s.getId(), trainer, "4", null, mp4("A.mp4"), webm("B.webm"), mov("C.mov")))
                .andExpect(status().isOk()).andReturn();
        List<String> expected = cloud.uploaded().stream().map(CloudinaryService.Asset::url).toList();
        assertThat(cloud.uploadedOriginalNames()).containsExactly("A.mp4", "B.webm", "C.mov");
        assertThat(urls(r)).containsExactlyElementsOf(expected).allMatch(u -> u.startsWith("https://"));

        MvcResult read = mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(trainer)))
                .andExpect(status().isOk()).andReturn();
        assertThat(urls(read)).containsExactlyElementsOf(expected);
    }

    @Test
    void sameOriginalNameIsStoredUnderDifferentRandomNames() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "4", null, mp4("same.mp4"), mp4("same.mp4"))).andExpect(status().isOk());
        var ids = cloud.uploaded().stream().map(CloudinaryService.Asset::publicId).toList();
        assertThat(ids).hasSize(2).doesNotHaveDuplicates();
        assertThat(ids).noneMatch(id -> id.contains("same"));
    }

    private List<String> urls(MvcResult r) throws Exception {
        List<String> out = new ArrayList<>();
        for (JsonNode n : json.readTree(r.getResponse().getContentAsString()).get("videoUrls")) out.add(n.asText());
        return out;
    }

    // ---- kiểm tra đầu vào -------------------------------------------------------------------------------

    @Test
    void elevenFilesIs400AndNothingIsSaved() throws Exception {
        TrainingSession s = done(2);
        MockMultipartFile[] files = new MockMultipartFile[11];
        for (int i = 0; i < 11; i++) files[i] = mp4("v" + i + ".mp4");
        mvc.perform(eval(s.getId(), trainer, "4", null, files)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
        assertNothingStored(s);
    }

    @Test
    void tenFilesAreAccepted() throws Exception {
        TrainingSession s = done(2);
        MockMultipartFile[] files = new MockMultipartFile[10];
        for (int i = 0; i < 10; i++) files[i] = mp4("v" + i + ".mp4");
        mvc.perform(eval(s.getId(), trainer, "4", null, files)).andExpect(status().isOk())
                .andExpect(jsonPath("$.videoUrls.length()").value(10));
    }

    @Test
    void ratingOutOfRangeOrMissingAndLongCommentAre400() throws Exception {
        TrainingSession s = done(2);
        for (String bad : new String[]{"0", "6", "abc"}) {
            mvc.perform(eval(s.getId(), trainer, bad, null, mp4("a.mp4"))).andExpect(status().isBadRequest());
        }
        mvc.perform(eval(s.getId(), trainer, null, null, mp4("a.mp4"))).andExpect(status().isBadRequest());
        mvc.perform(eval(s.getId(), trainer, "4", "x".repeat(1001), mp4("a.mp4"))).andExpect(status().isBadRequest());
        assertNothingStored(s);
        mvc.perform(eval(s.getId(), trainer, "4", "x".repeat(1000), mp4("a.mp4"))).andExpect(status().isOk());
    }

    @Test
    void noVideoPartIs400() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "4", null)).andExpect(status().isBadRequest());
        assertNothingStored(s);
    }

    @Test
    void emptyFileIs400() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "4", null, new MockMultipartFile("videos", "a.mp4", "video/mp4", new byte[0])))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        assertNothingStored(s);
    }

    @Test
    void textNamedMp4AviAndImageAre415() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "4", null, new MockMultipartFile("videos", "clip.mp4", "video/mp4", "hello".getBytes())))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.message").exists());
        mvc.perform(eval(s.getId(), trainer, "4", null, new MockMultipartFile("videos", "a.avi", "video/x-msvideo", aviBytes())))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(eval(s.getId(), trainer, "4", null, new MockMultipartFile("videos", "a.png", "image/png", pngBytes())))
                .andExpect(status().isUnsupportedMediaType());
        assertNothingStored(s);
    }

    @Test
    void tooLargeFileIs413() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "4", null, reportedSize("big.mp4", 100L * 1024 * 1024 + 1)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.message").exists());
        assertNothingStored(s);
    }

    // ---- điều kiện trước khi lưu file -------------------------------------------------------------------

    @Test
    void anotherTrainerGets403AndNoFileIsStored() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), otherTrainer, "4", null, mp4("a.mp4"))).andExpect(status().isForbidden());
        assertNothingStored(s);
    }

    @Test
    void otherRolesGet403() throws Exception {
        TrainingSession s = done(2);
        for (var who : List.of(vet, groom, owner, manager)) {
            mvc.perform(eval(s.getId(), who, "4", null, mp4("a.mp4"))).andExpect(status().isForbidden());
        }
        assertNothingStored(s);
    }

    @Test
    void afterFortyEightHoursIs400AndNoFileIsStored() throws Exception {
        TrainingSession s = done(49);
        mvc.perform(eval(s.getId(), trainer, "4", null, mp4("a.mp4"))).andExpect(status().isBadRequest());
        assertNothingStored(s);
    }

    @Test
    void notDoneSessionIs400AndNoFileIsStored() throws Exception {
        TrainingSession planned = session(plan, TODAY.plusDays(1), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(eval(planned.getId(), trainer, "4", null, mp4("a.mp4"))).andExpect(status().isBadRequest());
        assertThat(cloud.uploaded()).isEmpty();
    }

    @Test
    void alreadyEvaluatedIs400AndNoNewFileIsStored() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", s.getId()).with(as(trainer)), Map.of("rating", 4)))
                .andExpect(status().isOk());
        mvc.perform(eval(s.getId(), trainer, "5", null, mp4("a.mp4"))).andExpect(status().isBadRequest());
        assertThat(cloud.uploaded()).isEmpty();
        assertThat(sessions.findById(s.getId()).orElseThrow().getRating()).isEqualTo(4);
    }

    // ---- nguyên tử -------------------------------------------------------------------------------------

    @Test
    void secondUploadFailsThenFirstIsDeletedAndNothingIsSaved() throws Exception {
        TrainingSession s = done(2);
        int ownerNotes = titlesOf(owner).size();
        cloud.failOnVideoUpload(2);
        mvc.perform(eval(s.getId(), trainer, "5", "ok", mp4("a.mp4"), mp4("b.mp4"))).andExpect(status().isBadGateway());

        assertThat(cloud.uploaded()).hasSize(1);
        assertThat(cloud.deleted()).containsExactlyElementsOf(cloud.uploaded());
        TrainingSession fresh = sessions.findById(s.getId()).orElseThrow();
        assertThat(fresh.getEvaluatedAt()).isNull();
        assertThat(fresh.getRating()).isNull();
        assertThat(fresh.getVideos()).isEmpty();
        assertThat(titlesOf(owner)).hasSize(ownerNotes);
    }

    @Test
    void resendAfterAFailureSucceeds() throws Exception {
        TrainingSession s = done(2);
        cloud.failOnVideoUpload(2);
        mvc.perform(eval(s.getId(), trainer, "5", null, mp4("a.mp4"), mp4("b.mp4"))).andExpect(status().isBadGateway());
        cloud.reset();
        mvc.perform(eval(s.getId(), trainer, "5", null, mp4("a.mp4"), mp4("b.mp4"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.videoUrls.length()").value(2));
        assertThat(cloud.alive()).hasSize(2);
        assertThat(cloud.deleted()).isEmpty();
    }

    @Test
    void invalidSecondFileNeverUploadsTheFirst() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "5", null, mp4("a.mp4"),
                new MockMultipartFile("videos", "b.mp4", "video/mp4", "text".getBytes())))
                .andExpect(status().isUnsupportedMediaType());
        assertNothingStored(s);
    }

    // ---- quyền xem --------------------------------------------------------------------------------------

    @Test
    void ownerSeesVideosOnlyAfterEvaluationAndOtherOwnerGets403() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.videoUrls.length()").value(0));

        MvcResult r = mvc.perform(eval(s.getId(), trainer, "5", "Hay", mp4("a.mp4"), mp4("b.mp4"))).andExpect(status().isOk()).andReturn();
        List<String> expected = urls(r);
        assertThat(expected).hasSize(2);

        assertThat(urls(mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(owner))).andExpect(status().isOk()).andReturn()))
                .containsExactlyElementsOf(expected);
        assertThat(urls(mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(trainer))).andExpect(status().isOk()).andReturn()))
                .containsExactlyElementsOf(expected);

        var other = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(other))).andExpect(status().isForbidden());
    }

    // ---- video theo gói của chủ ngựa -------------------------------------------------------------------

    private void setPackage(ServicePackage p) {
        horse.setServicePackage(p);
        horses.saveAndFlush(horse);
    }

    private JsonNode ownerView(TrainingSession s) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(owner))).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString());
    }

    @Test
    void basicOwnerSeesNoUrlsButAnExplicitLockAfterEvaluationWithVideo() throws Exception {
        setPackage(ServicePackage.BASIC);
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "5", "Hay", mp4("a.mp4"))).andExpect(status().isOk());

        JsonNode v = ownerView(s);
        assertThat(v.get("evaluatedAt").isNull()).isFalse();
        assertThat(v.get("videosLocked").asBoolean()).isTrue();
        assertThat(v.get("videoUrls")).isEmpty();
        // nhân viên vẫn thấy video
        assertThat(urls(mvc.perform(get("/api/training-sessions/{id}", s.getId()).with(as(trainer))).andReturn())).hasSize(1);
    }

    @Test
    void advancedOwnerSeesTheUrlsAfterEvaluation() throws Exception {
        setPackage(ServicePackage.ADVANCED);
        TrainingSession s = done(2);
        mvc.perform(eval(s.getId(), trainer, "5", "Hay", mp4("a.mp4"))).andExpect(status().isOk());

        JsonNode v = ownerView(s);
        assertThat(v.get("videosLocked").asBoolean()).isFalse();
        assertThat(v.get("videoUrls")).hasSize(1);
        assertThat(v.get("videoUrls").get(0).asText()).startsWith("https://");
    }

    @Test
    void beforeEvaluationNoOneSeesALockOrALinkForEitherPackage() throws Exception {
        TrainingSession s = done(2);
        for (ServicePackage p : ServicePackage.values()) {
            setPackage(p);
            JsonNode v = ownerView(s);
            assertThat(v.get("evaluatedAt").isNull()).isTrue();
            assertThat(v.get("videosLocked").asBoolean()).isFalse();
            assertThat(v.get("videoUrls")).isEmpty();
        }
    }

    @Test
    void evaluationWithoutVideoNeverShowsALockToABasicOwner() throws Exception {
        setPackage(ServicePackage.BASIC);
        TrainingSession s = done(2);
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", s.getId()).with(as(trainer)),
                Map.of("rating", 4, "comment", "Tốt"))).andExpect(status().isOk());

        JsonNode v = ownerView(s);
        assertThat(v.get("evaluatedAt").isNull()).isFalse();
        assertThat(v.get("videosLocked").asBoolean()).isFalse();
        assertThat(v.get("videoUrls")).isEmpty();
    }

    @Test
    void unauthenticatedGets401() throws Exception {
        TrainingSession s = done(2);
        mvc.perform(multipart("/api/training-sessions/{id}/evaluate", s.getId()).file(mp4("a.mp4")).param("rating", "4"))
                .andExpect(status().isUnauthorized());
    }
}
