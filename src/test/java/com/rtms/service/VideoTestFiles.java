package com.rtms.service;

import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

/** Byte mẫu video hợp lệ và không hợp lệ cho test upload video. */
public final class VideoTestFiles {
    private VideoTestFiles() {}

    public static byte[] mp4Bytes() {
        byte[] b = new byte[64];
        b[3] = 0x18;
        System.arraycopy("ftypmp42".getBytes(StandardCharsets.US_ASCII), 0, b, 4, 8);
        return b;
    }

    public static byte[] movBytes() {
        byte[] b = new byte[64];
        b[3] = 0x14;
        System.arraycopy("ftypqt  ".getBytes(StandardCharsets.US_ASCII), 0, b, 4, 8);
        return b;
    }

    public static byte[] webmBytes() {
        byte[] b = new byte[64];
        b[0] = 0x1A; b[1] = 0x45; b[2] = (byte) 0xDF; b[3] = (byte) 0xA3;
        return b;
    }

    public static byte[] aviBytes() {
        byte[] b = new byte[64];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
        System.arraycopy("AVI LIST".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 8);
        return b;
    }

    public static byte[] pngBytes() {
        return new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 0, 0, 0};
    }

    public static MockMultipartFile mp4(String name) {
        return new MockMultipartFile("videos", name, "video/mp4", mp4Bytes());
    }

    public static MockMultipartFile mov(String name) {
        return new MockMultipartFile("videos", name, "video/quicktime", movBytes());
    }

    public static MockMultipartFile webm(String name) {
        return new MockMultipartFile("videos", name, "video/webm", webmBytes());
    }

    /** File báo dung lượng {@code size} mà không có thật trong bộ nhớ. */
    public static MockMultipartFile reportedSize(String name, long size) {
        return new MockMultipartFile("videos", name, "video/mp4", mp4Bytes()) {
            @Override public long getSize() { return size; }
        };
    }
}
