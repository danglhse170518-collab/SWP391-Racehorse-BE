package com.rtms.service;

import com.rtms.exception.ApiException;
import com.rtms.service.impl.CloudinaryServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class CloudinaryUploadErrorTest {
    @Test
    void forbiddenUploadExplainsPermissionsInsteadOfInvalidCredentials() {
        assertUploadError(HttpStatus.FORBIDDEN,
                "{\"error\":{\"message\":\"Request forbidden due to missing permissions (actions=[create])\"}}",
                "create/upload");
    }

    @Test
    void unauthorizedUploadStillExplainsCredentials() {
        assertUploadError(HttpStatus.UNAUTHORIZED,
                "{\"error\":{\"message\":\"Invalid Signature secret-must-not-leak\"}}",
                "từ chối xác thực");
    }

    @Test
    void providerPayloadTooLargeExplainsCloudinaryAccountLimit() {
        assertUploadError(HttpStatus.PAYLOAD_TOO_LARGE,
                "{\"error\":{\"message\":\"File size too large secret-must-not-leak\"}}",
                "giới hạn dung lượng của tài khoản", HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void providerBadRequestFileSizeErrorAlsoMapsToPayloadTooLarge() {
        assertUploadError(HttpStatus.BAD_REQUEST,
                "{\"error\":{\"message\":\"File size too large. Got 12000000. Maximum is 10000000. secret-must-not-leak\"}}",
                "gói Cloudinary", HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void unrelatedBadRequestDoesNotBecomeAFileSizeErrorOrLeakResponse() {
        assertUploadError(HttpStatus.BAD_REQUEST,
                "{\"error\":{\"message\":\"Invalid image file secret-must-not-leak\"}}",
                "HTTP 400", HttpStatus.BAD_GATEWAY);
    }

    private void assertUploadError(HttpStatus upstreamStatus, String upstreamBody, String expectedMessage) {
        assertUploadError(upstreamStatus, upstreamBody, expectedMessage, HttpStatus.BAD_GATEWAY);
    }

    private void assertUploadError(HttpStatus upstreamStatus, String upstreamBody, String expectedMessage,
                                   HttpStatus expectedStatus) {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var service = new CloudinaryServiceImpl("test-cloud", "test-key", "secret-must-not-leak",
                new UploadPolicyService(new MultipartProperties()));
        ReflectionTestUtils.setField(service, "client", builder.build());
        server.expect(requestTo("https://api.cloudinary.com/v1_1/test-cloud/image/upload"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body(upstreamBody));
        var file = new MockMultipartFile("file", "horse.png", "image/png",
                new byte[]{(byte)137, 80, 78, 71, 13, 10, 26, 10, 0});
        assertThatThrownBy(() -> service.upload(file, true))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(expectedStatus);
                    assertThat(error.getMessage()).contains(expectedMessage).doesNotContain("secret-must-not-leak");
                    if (upstreamStatus == HttpStatus.FORBIDDEN) {
                        assertThat(error.getMessage()).doesNotContain("từ chối xác thực");
                    }
                });
        server.verify();
    }

    // ---- video (flow2-backend-fixes-and-video-upload 6.1) -------------------------------------------------

    private CloudinaryServiceImpl videoService(RestClient.Builder builder) {
        var service = new CloudinaryServiceImpl("test-cloud", "test-key", "secret-must-not-leak",
                new UploadPolicyService(new MultipartProperties()));
        ReflectionTestUtils.setField(service, "videoClient", builder.build());
        return service;
    }

    private MockMultipartFile video() {
        return new MockMultipartFile("videos", "clip.mp4", "video/mp4", com.rtms.service.VideoTestFiles.mp4Bytes());
    }

    private void assertVideoError(HttpStatus upstream, String body, String message, HttpStatus expected) {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var service = videoService(builder);
        server.expect(requestTo("https://api.cloudinary.com/v1_1/test-cloud/video/upload"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(upstream).contentType(MediaType.APPLICATION_JSON).body(body));
        assertThatThrownBy(() -> service.uploadVideo(video())).isInstanceOfSatisfying(ApiException.class, error -> {
            assertThat(error.getStatus()).isEqualTo(expected);
            assertThat(error.getMessage()).contains(message).doesNotContain("secret-must-not-leak");
        });
        server.verify();
    }

    @Test
    void videoUnauthorizedAndForbiddenAreBadGatewayWithoutLeakingSecrets() {
        assertVideoError(HttpStatus.UNAUTHORIZED, "{\"error\":{\"message\":\"Invalid Signature secret-must-not-leak\"}}",
                "Cloudinary", HttpStatus.BAD_GATEWAY);
        assertVideoError(HttpStatus.FORBIDDEN, "{\"error\":{\"message\":\"forbidden secret-must-not-leak\"}}",
                "Cloudinary", HttpStatus.BAD_GATEWAY);
    }

    @Test
    void videoProviderPayloadTooLargeIs413() {
        assertVideoError(HttpStatus.PAYLOAD_TOO_LARGE, "{\"error\":{\"message\":\"File size too large secret-must-not-leak\"}}",
                "Cloudinary", HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void videoProviderFileSizeBadRequestIs413AndOtherBadRequestIs502() {
        assertVideoError(HttpStatus.BAD_REQUEST, "{\"error\":{\"message\":\"File size too large. Got 1. Maximum is 0.\"}}",
                "Cloudinary", HttpStatus.PAYLOAD_TOO_LARGE);
        assertVideoError(HttpStatus.BAD_REQUEST, "{\"error\":{\"message\":\"Invalid video file secret-must-not-leak\"}}",
                "HTTP 400", HttpStatus.BAD_GATEWAY);
    }

    @Test
    void videoServerErrorIsBadGateway() {
        assertVideoError(HttpStatus.INTERNAL_SERVER_ERROR, "boom secret-must-not-leak", "Cloudinary", HttpStatus.BAD_GATEWAY);
    }

    @Test
    void videoSuccessReturnsAnHttpsVideoAssetWithAUuidPublicId() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var service = videoService(builder);
        server.expect(requestTo("https://api.cloudinary.com/v1_1/test-cloud/video/upload"))
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"secure_url\":\"https://res.cloudinary.com/test-cloud/video/upload/v1/rtms/training/videos/x.mp4\","
                                + "\"public_id\":\"rtms/training/videos/x\",\"resource_type\":\"video\"}"));
        var asset = service.uploadVideo(video());
        assertThat(asset.resourceType()).isEqualTo("video");
        assertThat(asset.url()).startsWith("https://");
        assertThat(asset.publicId()).isNotBlank();
        server.verify();
    }
}
