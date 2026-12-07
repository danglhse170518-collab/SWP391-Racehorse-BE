package com.rtms.support;

import com.rtms.service.EmailService;
import org.mockito.ArgumentCaptor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

/** Lấy mã xác minh 6 số trong email gần nhất gửi tới địa chỉ cho trước (EmailService đã mock). */
public final class EmailCodes {

    private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");

    private EmailCodes() {
    }

    public static String lastCode(EmailService emailService, String email) {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService, atLeastOnce()).send(eq(email), anyString(), body.capture());
        Matcher m = CODE.matcher(body.getValue());
        if (!m.find()) throw new AssertionError("Email không có mã xác minh: " + body.getValue());
        return m.group(1);
    }
}
