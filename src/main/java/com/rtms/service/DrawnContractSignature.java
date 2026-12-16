package com.rtms.service;

import com.rtms.exception.ApiException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

final class DrawnContractSignature {

    private static final String PNG_PREFIX = "data:image/png;base64,";
    private static final int MAX_INPUT_BYTES = 300_000;
    private static final int MAX_DIMENSION = 2_048;
    private static final long MAX_PIXELS = 1_000_000;

    private DrawnContractSignature() {}

    static byte[] decode(String value) {
        if (!value.startsWith(PNG_PREFIX) || value.length() > PNG_PREFIX.length() + 400_000) {
            throw ApiException.badRequest("Chữ ký phải là ảnh PNG dạng data URL, tối đa 300 KB.");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(value.substring(PNG_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Dữ liệu chữ ký không hợp lệ.");
        }
        if (bytes.length == 0 || bytes.length > MAX_INPUT_BYTES) {
            throw ApiException.badRequest("Chữ ký phải là ảnh PNG tối đa 300 KB.");
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw ApiException.badRequest("Không đọc được ảnh chữ ký.");
            var reader = readers.next();
            try {
                if (!"png".equalsIgnoreCase(reader.getFormatName())) {
                    throw ApiException.badRequest("Chữ ký phải là ảnh PNG.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 2 || height < 2 || width > MAX_DIMENSION || height > MAX_DIMENSION
                        || (long) width * height > MAX_PIXELS) {
                    throw ApiException.badRequest("Kích thước chữ ký không hợp lệ.");
                }
                BufferedImage image = reader.read(0);
                if (!hasVisibleStroke(image)) throw ApiException.badRequest("Vui lòng vẽ chữ ký.");
                var normalized = new ByteArrayOutputStream();
                ImageIO.write(image, "PNG", normalized);
                return normalized.toByteArray();
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw ApiException.badRequest("Không đọc được ảnh chữ ký.");
        }
    }

    private static boolean hasVisibleStroke(BufferedImage image) {
        for (int row = 0; row < image.getHeight(); row++) {
            for (int col = 0; col < image.getWidth(); col++) {
                int pixel = image.getRGB(col, row);
                if ((pixel >>> 24) >= 32 && (pixel & 0xffffff) != 0xffffff) return true;
            }
        }
        return false;
    }
}
