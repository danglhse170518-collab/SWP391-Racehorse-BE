package com.rtms.service;

import com.rtms.exception.ApiException;
import com.rtms.service.impl.CloudinaryServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

class CloudinaryServiceTest {

    @Test
    void rejectsMissingConfigurationAndForgedFile() {
        var missing = new CloudinaryServiceImpl("", "", "", new UploadPolicyService(new MultipartProperties()));
        assertThatThrownBy(() -> missing.upload(new MockMultipartFile("file", new byte[]{1}), true))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(503));
        var configured = new CloudinaryServiceImpl("test", "test", "test", new UploadPolicyService(new MultipartProperties()));
        assertThatThrownBy(() -> configured.upload(
                new MockMultipartFile("file", "bad.png", "image/png", new byte[]{1, 2, 3}), true))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
        assertThatThrownBy(() -> configured.upload(
                new MockMultipartFile("file", "bad.pdf", "application/pdf", "%PDF-1.7".getBytes()), true))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void openOnlyDownloadsFromOwnCloudinaryAccount() {
        var service = new CloudinaryServiceImpl("test", "test", "test", new UploadPolicyService(new MultipartProperties()));
        for (String url : new String[]{null, "http://169.254.169.254/latest/meta-data",
                "https://res.cloudinary.com/other-account/raw/upload/doc.pdf", "https://evil.example/res.cloudinary.com/test/x"}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.open(url))
                    .isInstanceOfSatisfying(com.rtms.exception.ApiException.class,
                            e -> org.assertj.core.api.Assertions.assertThat(e.getStatus().value()).isEqualTo(404));
        }
    }

    @Test
    void rollbackRemovesNewAssetAndCommitRemovesOldAsset() {
        for (int status : new int[]{TransactionSynchronization.STATUS_COMMITTED, TransactionSynchronization.STATUS_ROLLED_BACK}) {
            var service = spy(new CloudinaryServiceImpl("test", "test", "test", new UploadPolicyService(new MultipartProperties())));
            var uploaded = new CloudinaryService.Asset("new", "new", "image");
            var old = new CloudinaryService.Asset("old", "old", "image");
            doNothing().when(service).delete(any());
            TransactionSynchronizationManager.initSynchronization();
            try {
                service.trackReplacement(uploaded, old);
                verify(service, never()).delete(any());
                TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(status));
                verify(service).delete(status == TransactionSynchronization.STATUS_COMMITTED ? old : uploaded);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
    }
}
