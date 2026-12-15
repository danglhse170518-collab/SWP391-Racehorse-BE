package com.rtms.service;

import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Kiểm tra video đánh giá trước khi tải lên: số file 1-10, không rỗng (400), dung lượng (413), loại khai báo,
 * đuôi file và nội dung thật MP4/MOV/WebM (415).
 */
@Component
@RequiredArgsConstructor
public class VideoUploadValidator {

    private final UploadPolicyService policy;

    public void validate(List<MultipartFile> files) {
        int max = UploadPolicyService.MAX_VIDEO_FILES;
        if (files == null || files.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn ít nhất 1 video.");
        }
        if (files.size() > max) {
            throw ApiException.badRequest("Chỉ đính kèm tối đa " + max + " video cho mỗi đánh giá.");
        }
        files.forEach(this::validateOne);
    }

    void validateOne(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("File video phải có dữ liệu.");
        }
        long limit = policy.maxVideoFileBytes();
        if (limit > 0 && file.getSize() > limit) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Video vượt quá dung lượng cho phép (" + policy.videoLimitLabel() + ").");
        }
        String type = file.getContentType() == null ? "" : file.getContentType().split(";")[0].trim().toLowerCase(Locale.ROOT);
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        boolean webm = type.equals("video/webm") && ext.equals("webm");
        boolean iso = (type.equals("video/mp4") && ext.equals("mp4")) || (type.equals("video/quicktime") && ext.equals("mov"))
                || (type.equals("video/mp4") && ext.equals("mov")) || (type.equals("video/quicktime") && ext.equals("mp4"));
        if (!webm && !iso) throw unsupported();
        byte[] head = new byte[12];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw ApiException.badRequest("Không đọc được file video.");
        }
        boolean validContent = webm
                ? read >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45 && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3
                : read >= 12 && new String(head, 4, 4, StandardCharsets.US_ASCII).equals("ftyp");
        if (!validContent) throw unsupported();
    }

    private static ApiException unsupported() {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Chỉ hỗ trợ video MP4, WebM hoặc MOV với nội dung đúng định dạng.");
    }
}
