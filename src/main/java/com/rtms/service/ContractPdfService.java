package com.rtms.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class ContractPdfService {
    public record Section(String title, List<String> lines) {}

    public record Signature(String side, String name, LocalDateTime signedAt, byte[] png) {}

    private static final String TITLE = "HỢP ĐỒNG CHĂM SÓC VÀ HUẤN LUYỆN NGỰA";

    // PDFBox includes Liberation Sans and its SIL Open Font License in the dependency JAR.
    private static final String FONT_RESOURCE = "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";

    public byte[] render(long contractId, int versionNumber, String contentHash, List<Section> sections,
                         List<Signature> signatures) {
        try (var document = new PDDocument();
             var fontInput = PDType0Font.class.getResourceAsStream(FONT_RESOURCE);
             var output = new ByteArrayOutputStream()) {
            if (fontInput == null) throw new IOException("Thiếu phông chữ hợp đồng.");
            var font = PDType0Font.load(document, fontInput);
            document.getDocumentInformation().setTitle(TITLE);
            document.getDocumentInformation().setSubject("Hợp đồng #" + contractId + " · Phiên bản " + versionNumber);
            try (var layout = new Layout(document, font, contractId, versionNumber)) {
                layout.newPage();
                layout.heading(contentHash);
                for (Section section : sections) layout.section(section);
                layout.signatures(signatures);
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể tạo PDF hợp đồng.", exception);
        }
    }

    private static final class Layout implements AutoCloseable {
        private static final PDRectangle PAGE_SIZE = PDRectangle.A4;
        private static final float MARGIN = 48;
        private static final float CONTENT_WIDTH = PAGE_SIZE.getWidth() - 2 * MARGIN;
        private static final float CONTENT_BOTTOM = 59;
        private static final float BODY_SIZE = 10.5f;
        private static final float BODY_LEADING = 15;
        private static final float CARD_GAP = 12;
        private static final float CARD_PADDING = 13;
        private static final float CARD_WIDTH = (CONTENT_WIDTH - CARD_GAP) / 2;
        private static final float SIGNATURE_HEIGHT = 57;
        private static final Color INK = new Color(24, 34, 42);
        private static final Color MUTED = new Color(79, 92, 104);
        private static final Color RULE = new Color(202, 214, 217);
        private static final Color ACCENT = new Color(28, 76, 72);
        private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss");

        private final PDDocument document;
        private final PDType0Font font;
        private final long contractId;
        private final int versionNumber;
        private PDPageContentStream stream;
        private float cursor;

        private Layout(PDDocument document, PDType0Font font, long contractId, int versionNumber) {
            this.document = document;
            this.font = font;
            this.contractId = contractId;
            this.versionNumber = versionNumber;
        }

        private void newPage() throws IOException {
            close();
            var page = new PDPage(PAGE_SIZE);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            float top = PAGE_SIZE.getHeight() - MARGIN;
            text("RTMS", MARGIN, top, 10, ACCENT, true);
            String identity = "Hợp đồng #" + contractId + "  ·  Phiên bản " + versionNumber;
            text(identity, PAGE_SIZE.getWidth() - MARGIN - width(identity, 9), top, 9, MUTED, false);
            rule(top - 11);
            rule(45);
            String pageNumber = "Trang " + document.getNumberOfPages();
            text(pageNumber, PAGE_SIZE.getWidth() - MARGIN - width(pageNumber, 9), 30, 9, MUTED, false);
            cursor = top - 34;
        }

        private void heading(String contentHash) throws IOException {
            for (String line : wrap(TITLE, 21, CONTENT_WIDTH)) {
                text(line, MARGIN + (CONTENT_WIDTH - width(line, 21)) / 2, cursor, 21, INK, true);
                cursor -= 26;
            }
            paragraph("Mã băm nội dung (SHA-256)  " + contentHash, 8.5f, 12, MUTED);
            cursor -= 6;
            rule(cursor);
            cursor -= 15;
        }

        private void section(Section section) throws IOException {
            List<String> title = wrap(section.title(), 12, CONTENT_WIDTH);
            ensureSpace(title.size() * 17f + BODY_LEADING + 3);
            for (String line : title) {
                text(line, MARGIN, cursor, 12, ACCENT, true);
                cursor -= 17;
            }
            cursor -= 3;
            for (String line : section.lines()) {
                paragraph(line, BODY_SIZE, BODY_LEADING, INK);
            }
            cursor -= 12;
        }

        private void signatures(List<Signature> signatures) throws IOException {
            for (int i = 0; i < signatures.size(); i += 2) {
                List<SignatureCard> row = new ArrayList<>(2);
                for (Signature signature : signatures.subList(i, Math.min(i + 2, signatures.size()))) {
                    float innerWidth = CARD_WIDTH - 2 * CARD_PADDING;
                    row.add(new SignatureCard(
                            wrap(signature.side(), 11, innerWidth),
                            wrap(signature.name(), 11, innerWidth),
                            wrap("Ký lúc " + DATE_TIME.format(signature.signedAt()), 9, innerWidth),
                            PDImageXObject.createFromByteArray(document, signature.png(), "signature")));
                }
                float height = 0;
                for (SignatureCard card : row) height = Math.max(height, card.height());
                ensureSpace(height + 24);
                if (i == 0) {
                    text("XÁC NHẬN KÝ HỢP ĐỒNG", MARGIN, cursor, 12, ACCENT, true);
                    cursor -= 19;
                }
                for (int column = 0; column < row.size(); column++) {
                    float left = MARGIN + column * (CARD_WIDTH + CARD_GAP);
                    drawSignatureCard(row.get(column), left, cursor + 4, height);
                }
                cursor -= height + 10;
            }
        }

        private void drawSignatureCard(SignatureCard card, float left, float top, float height) throws IOException {
            stream.setStrokingColor(RULE);
            stream.setLineWidth(0.7f);
            stream.addRect(left, top - height, CARD_WIDTH, height);
            stream.stroke();
            float x = left + CARD_PADDING;
            float y = top - CARD_PADDING - 9;
            for (String line : card.side()) {
                text(line, x, y, 11, ACCENT, true);
                y -= 15;
            }
            float imageMaxWidth = CARD_WIDTH - 2 * CARD_PADDING;
            float imageScale = Math.min(imageMaxWidth / card.image().getWidth(),
                    SIGNATURE_HEIGHT / card.image().getHeight());
            float imageWidth = card.image().getWidth() * imageScale;
            float imageHeight = card.image().getHeight() * imageScale;
            float imageY = y - SIGNATURE_HEIGHT - 4;
            stream.drawImage(card.image(), x + (imageMaxWidth - imageWidth) / 2,
                    imageY + (SIGNATURE_HEIGHT - imageHeight) / 2, imageWidth, imageHeight);
            y = imageY - 11;
            for (String line : card.name()) {
                text(line, x, y, 11, INK, true);
                y -= 15;
            }
            for (String line : card.date()) {
                text(line, x, y, 9, MUTED, false);
                y -= 12;
            }
        }

        private record SignatureCard(List<String> side, List<String> name, List<String> date, PDImageXObject image) {
            private float height() {
                return 2 * CARD_PADDING + 15f * (side.size() + name.size()) + SIGNATURE_HEIGHT + 12f * date.size() + 12;
            }
        }

        private void paragraph(String paragraph, float size, float leading, Color color) throws IOException {
            for (String newline : paragraph.split("\\R", -1)) {
                for (String line : wrap(newline, size, CONTENT_WIDTH)) {
                    ensureSpace(leading);
                    text(line, MARGIN, cursor, size, color, false);
                    cursor -= leading;
                }
            }
        }

        private void ensureSpace(float required) throws IOException {
            if (cursor - required < CONTENT_BOTTOM) newPage();
        }

        private List<String> wrap(String source, float size, float limit) throws IOException {
            var lines = new ArrayList<String>();
            var line = new StringBuilder();
            float lineWidth = 0;
            float space = width(" ", size);
            for (String word : printable(source).strip().split(" +")) {
                float wordWidth = width(word, size);
                if (!line.isEmpty() && lineWidth + space + wordWidth > limit) {
                    lines.add(line.toString());
                    line.setLength(0);
                    lineWidth = 0;
                }
                if (wordWidth <= limit) {
                    if (!line.isEmpty()) {
                        line.append(' ');
                        lineWidth += space;
                    }
                    line.append(word);
                    lineWidth += wordWidth;
                    continue;
                }
                for (int offset = 0; offset < word.length();) {
                    int codePoint = word.codePointAt(offset);
                    String glyph = Character.toString(codePoint);
                    float glyphWidth = width(glyph, size);
                    if (!line.isEmpty() && lineWidth + glyphWidth > limit) {
                        lines.add(line.toString());
                        line.setLength(0);
                        lineWidth = 0;
                    }
                    line.append(glyph);
                    lineWidth += glyphWidth;
                    offset += Character.charCount(codePoint);
                }
            }
            if (!line.isEmpty() || lines.isEmpty()) lines.add(line.toString());
            return lines;
        }

        private String printable(String value) {
            var unicodeCmap = font.getCmapLookup();
            var buffer = new StringBuilder(value.length());
            Normalizer.normalize(value, Normalizer.Form.NFC).codePoints().forEach(codePoint -> {
                if (Character.isISOControl(codePoint) || Character.isSpaceChar(codePoint)) {
                    buffer.append(' ');
                } else {
                    buffer.appendCodePoint(unicodeCmap.getGlyphId(codePoint) != 0 ? codePoint : '□');
                }
            });
            return buffer.toString();
        }

        private float width(String value, float size) throws IOException {
            return font.getStringWidth(value) * size / 1000;
        }

        private void text(String line, float x, float y, float size, Color color, boolean bold) throws IOException {
            stream.beginText();
            stream.setFont(font, size);
            stream.setNonStrokingColor(color);
            stream.setStrokingColor(color);
            stream.setLineWidth(0.25f);
            stream.setRenderingMode(bold ? RenderingMode.FILL_STROKE : RenderingMode.FILL);
            stream.newLineAtOffset(x, y);
            stream.showText(line);
            stream.endText();
        }

        private void rule(float y) throws IOException {
            stream.setStrokingColor(RULE);
            stream.setLineWidth(0.7f);
            stream.moveTo(MARGIN, y);
            stream.lineTo(PAGE_SIZE.getWidth() - MARGIN, y);
            stream.stroke();
        }

        @Override
        public void close() throws IOException {
            if (stream != null) {
                stream.close();
                stream = null;
            }
        }
    }
}
