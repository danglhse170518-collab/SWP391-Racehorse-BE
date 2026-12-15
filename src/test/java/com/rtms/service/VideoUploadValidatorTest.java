package com.rtms.service;

import com.rtms.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

import static com.rtms.service.VideoTestFiles.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Kiểm tra video (task 6.3): số file, rỗng, dung lượng, loại khai báo, đuôi và magic bytes. */
class VideoUploadValidatorTest {

    private final VideoUploadValidator validator = new VideoUploadValidator(new UploadPolicyService(new MultipartProperties()));

    private void assertStatus(List<MultipartFile> files, HttpStatus status) {
        assertThatThrownBy(() -> validator.validate(files)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(status));
    }

    @Test
    void validMp4MovAndWebmPass() {
        assertThatCode(() -> validator.validate(List.of(mp4("a.mp4"), mov("b.mov"), webm("c.webm")))).doesNotThrowAnyException();
    }

    @Test
    void extensionIsCaseInsensitive() {
        assertThatCode(() -> validator.validate(List.of(mp4("A.MP4")))).doesNotThrowAnyException();
    }

    @Test
    void oneToTenFilesAreAcceptedZeroAndElevenAreNot() {
        List<MultipartFile> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add(mp4("v" + i + ".mp4"));
        assertThatCode(() -> validator.validate(ten)).doesNotThrowAnyException();
        List<MultipartFile> eleven = new ArrayList<>(ten);
        eleven.add(mp4("v10.mp4"));
        assertStatus(eleven, HttpStatus.BAD_REQUEST);
        assertStatus(List.of(), HttpStatus.BAD_REQUEST);
        assertStatus(null, HttpStatus.BAD_REQUEST);
    }

    @Test
    void emptyFileIs400() {
        assertStatus(List.of(new MockMultipartFile("videos", "a.mp4", "video/mp4", new byte[0])), HttpStatus.BAD_REQUEST);
    }

    @Test
    void textInsideAnMp4NameIs415() {
        assertStatus(List.of(new MockMultipartFile("videos", "clip.mp4", "video/mp4", "đây là văn bản, không phải video".getBytes())),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void aviAndImagesAre415() {
        assertStatus(List.of(new MockMultipartFile("videos", "a.avi", "video/x-msvideo", aviBytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertStatus(List.of(new MockMultipartFile("videos", "a.mp4", "video/mp4", aviBytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertStatus(List.of(new MockMultipartFile("videos", "a.png", "image/png", pngBytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertStatus(List.of(new MockMultipartFile("videos", "a.mp4", "image/png", pngBytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void declaredTypeMustMatchTheRealContent() {
        // WebM khai báo mp4 và ngược lại.
        assertStatus(List.of(new MockMultipartFile("videos", "a.mp4", "video/mp4", webmBytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertStatus(List.of(new MockMultipartFile("videos", "a.webm", "video/webm", mp4Bytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void wrongExtensionIs415() {
        assertStatus(List.of(new MockMultipartFile("videos", "a.exe", "video/mp4", mp4Bytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertStatus(List.of(new MockMultipartFile("videos", "noext", "video/mp4", mp4Bytes())), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void perFileLimitIsInclusiveAndTooLargeIs413() {
        long limit = 100L * 1024 * 1024;
        assertThatCode(() -> validator.validate(List.of(reportedSize("a.mp4", limit)))).doesNotThrowAnyException();
        assertStatus(List.of(reportedSize("a.mp4", limit + 1)), HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void oneBadFileAmongGoodOnesFailsTheWholeBatch() {
        assertStatus(List.of(mp4("a.mp4"), new MockMultipartFile("videos", "b.mp4", "video/mp4", "text".getBytes())),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }
}
