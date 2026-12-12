package com.rtms.service;

import com.rtms.config.AppProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Email gửi sau khi commit trên luồng riêng; transaction rollback thì không gửi; chưa cấu hình thì chỉ ghi log. */
class EmailServiceTest {

    @SuppressWarnings("unchecked")
    private final EmailService service = spy(new EmailService(mock(ObjectProvider.class),
            new AppProperties(null, null, null, null, null, null, new AppProperties.Mail("no-reply@rtms.local")),
            "", "", "", "", "RTMS"));

    @AfterEach
    void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void withoutConfigurationItOnlyLogs() {
        assertThatCode(() -> service.deliver("a@test.local", "Tiêu đề", "Nội dung")).doesNotThrowAnyException();
    }

    @Test
    void outsideTransactionSendsInBackground() {
        service.send("a@test.local", "S", "B");
        verify(service, timeout(2000)).deliver("a@test.local", "S", "B");
    }

    @Test
    void insideTransactionSendsOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        service.send("a@test.local", "S", "B");
        verify(service, after(300).never()).deliver(anyString(), anyString(), anyString());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(service, timeout(2000)).deliver("a@test.local", "S", "B");
    }

    @Test
    void rolledBackTransactionSendsNothing() {
        TransactionSynchronizationManager.initSynchronization();
        service.send("a@test.local", "S", "B");
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(service, after(500).never()).deliver(anyString(), anyString(), anyString());
    }
}
