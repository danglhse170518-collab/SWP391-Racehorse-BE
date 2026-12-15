package com.rtms.service;

import com.rtms.exception.ApiException;
import com.rtms.handler.GlobalExceptionHandler;
import com.rtms.service.impl.CloudinaryServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.*;

class UploadLimitsTest {
    private UploadPolicyService policy(long maxBytes, long requestBytes) {
        var properties = new MultipartProperties();
        properties.setMaxFileSize(DataSize.ofBytes(maxBytes));
        properties.setMaxRequestSize(DataSize.ofBytes(requestBytes));
        return new UploadPolicyService(properties);
    }

    private MockMultipartFile fileWithReportedSize(long size) {
        return new MockMultipartFile("file", "horse.png", "image/png", new byte[]{1}) {
            @Override public long getSize() { return size; }
            @Override public byte[] getBytes() { throw new AssertionError("Oversized file content must not be read"); }
        };
    }

    @Test
    void configuredBoundaryIsInclusiveAndUsesBytesWithoutReadingTheBody() {
        long limit = 2L * 1024 * 1024;
        var policy = policy(limit, 3L * 1024 * 1024);
        assertThat(policy.limits().maxFileBytes()).isEqualTo(limit);
        assertThat(policy.limits().maxRequestBytes()).isEqualTo(3L * 1024 * 1024);
        assertThatCode(() -> policy.validateFile(fileWithReportedSize(limit))).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.validateFile(fileWithReportedSize(limit + 1)))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test
    void unlimitedPhotosKeepTheExistingDocumentLimit() {
        var policy = policy(-1, -1);
        long aboveOldLimit = 50L * 1024 * 1024 + 1;
        assertThat(policy.limits().maxFileBytes()).isEqualTo(-1);
        assertThat(policy.limits().maxRequestBytes()).isEqualTo(-1);
        assertThatCode(() -> policy.validateFile(fileWithReportedSize(aboveOldLimit))).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.validateHorseDocument(fileWithReportedSize(aboveOldLimit)))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test
    void cloudinaryServiceRejectsAboveConfiguredLimitBeforeReadingOrSendingContent() {
        var service = new CloudinaryServiceImpl("test-cloud", "test-key", "test-secret",
                policy(50L * 1024 * 1024, 51L * 1024 * 1024));
        assertThatThrownBy(() -> service.upload(fileWithReportedSize(50L * 1024 * 1024 + 1), true))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
                    assertThat(error.getMessage()).contains("50");
                });
    }

    @Test
    void multipartErrorUsesConfiguredFileAndRequestLimits() {
        var handler = new GlobalExceptionHandler(policy(2L * 1024 * 1024, 3L * 1024 * 1024));
        var response = handler.handleTooLarge(new MaxUploadSizeExceededException(-1));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).contains("2 MB", "3 MB").doesNotContain("10 MB");
    }

    @Test
    void videoLimitsAreAddedAndOldFieldsKeepTheirValues() {
        var limits = policy(2L * 1024 * 1024, 3L * 1024 * 1024).limits();
        assertThat(limits.maxFileBytes()).isEqualTo(2L * 1024 * 1024);
        assertThat(limits.maxRequestBytes()).isEqualTo(3L * 1024 * 1024);
        assertThat(limits.photoTypes()).containsExactly("image/jpeg", "image/png", "image/webp");
        assertThat(limits.maxVideoFileBytes()).isEqualTo(100L * 1024 * 1024);
        assertThat(limits.maxVideoFiles()).isEqualTo(10);
        assertThat(limits.videoTypes()).containsExactlyInAnyOrder("video/mp4", "video/webm", "video/quicktime");
    }

    @Test
    void videoLimitDoesNotFollowThePhotoLimit() {
        assertThat(policy(1024, 4096).limits().maxVideoFileBytes()).isEqualTo(100L * 1024 * 1024);
        assertThat(policy(-1, -1).limits().maxVideoFileBytes()).isEqualTo(100L * 1024 * 1024);
    }
}
