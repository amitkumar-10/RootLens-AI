package com.rootlens.backend.report.service;

import com.rootlens.backend.agent.dto.RecommendedAction;
import com.rootlens.backend.report.dto.InvestigationReportResponse;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.*;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class InvestigationPdfService {
    public byte[] render(InvestigationReportResponse report) throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.getDocumentInformation().setTitle("RootLens AI | Incident " + report.incidentId());
            try (Layout layout = new Layout(document, report)) {
                layout.writeReport();
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return bytes.toByteArray();
        }
    }

    // Each download owns its fonts, page cursor and content stream.
    private static final class Layout implements Closeable {
        private static final Color INK = new Color(21, 43, 67);
        private static final Color TEAL = new Color(0, 104, 100);
        private static final Color MUTED = new Color(72, 91, 109);
        private static final Color LIGHT = new Color(230, 244, 241);
        private static final DateTimeFormatter UTC =
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss 'UTC'", Locale.ROOT)
                        .withZone(ZoneOffset.UTC);
        private final PDDocument doc;
        private final InvestigationReportResponse incident;
        private final PDType0Font regular, bold;
        private PDPageContentStream out;
        private int page;
        private float y;

        Layout(PDDocument doc, InvestigationReportResponse incident) throws IOException {
            this.doc = doc;
            this.incident = incident;
            regular = font("DejaVuSans.ttf");
            bold = font("DejaVuSans-Bold.ttf");
        }

        private PDType0Font font(String name) throws IOException {
            try (InputStream in = InvestigationPdfService.class.getResourceAsStream("/fonts/" + name)) {
                if (in == null) throw new IOException("Missing classpath font: " + name);
                return PDType0Font.load(doc, in, true);
            }
        }

        private void writeReport() throws IOException {
            var r = incident.report();
            newPage();
            block(incident.title(), 20, bold, INK);
            block(incident.serviceName() + "   /   " + incident.source() + "   /   "
                    + incident.severity() + "   /   " + incident.incidentStatus(), 10, bold, TEAL);
            field("Project", incident.projectId());
            field("Alert time", UTC.format(incident.incidentStartedAt()));
            field("Investigation started", UTC.format(incident.investigationStartedAt()));
            field("Completed", UTC.format(incident.investigationCompletedAt()));
            field("Investigation", incident.investigationStatus() + "   /   "
                    + incident.executionTimeMs() + " ms   /   Retries " + incident.retryCount());
            field("Alert description (as received)", incident.description());

            heading("01    Investigation findings");
            block(r.summary(), 10, regular, INK);
            field("Probable cause", r.probableRootCause());
            field("Confidence", r.confidence() + "  /  " + r.confidenceReason());
            field("Impact", r.impact());
            if (r.affectedComponents() != null && !r.affectedComponents().isEmpty()) {
                field("Affected components", String.join(", ", r.affectedComponents()));
            }

            heading("02    Recorded evidence");
            if (r.evidence() == null || r.evidence().isEmpty()) {
                block("No usable tool observations were recorded.", 10, regular, MUTED);
            } else {
                for (var item : r.evidence()) {
                    room(62);
                    block(item.source() + "   /   " + item.toolName(), 10, bold, TEAL);
                    block(item.observation(), 10, regular, INK);
                    block(item.significance(), 9, regular, MUTED);
                    y -= 4;
                }
            }

            heading("03    Gaps and alternative explanations");
            entries("Missing evidence", r.missingEvidence());
            entries("Alternative", r.alternativeExplanations());
            heading("04    Recommended actions");
            block("Recommendations require human review. This report authorizes no changes.",
                    9, bold, TEAL);
            actions("Immediate", r.immediateActions());
            actions("Preventive", r.preventiveActions());
        }

        private void actions(String kind, List<RecommendedAction> actions) throws IOException {
            if (actions == null || actions.isEmpty()) {
                field(kind + " actions", "None recorded");
                return;
            }
            for (var item : actions) {
                room(65);
                block(kind + "   /   " + item.priority() + "   /   " + item.title(), 10, bold, INK);
                block(item.description(), 10, regular, INK);
                field("Expected outcome", item.expectedOutcome());
                field("Risk", item.risk());
                y -= 5;
            }
        }

        private void entries(String name, List<String> values) throws IOException {
            if (values == null || values.isEmpty()) field(name, "None recorded");
            else for (String value : values) field(name, value);
        }

        private void field(String name, Object value) throws IOException {
            block(name + "  /  " + Objects.toString(value, "Unavailable"), 9, regular, MUTED);
        }

        private void newPage() throws IOException {
            close();
            PDPage next = new PDPage(PDRectangle.A4);
            doc.addPage(next);
            out = new PDPageContentStream(doc, next);
            page++;
            rect(0, 788, 596, 54, INK);
            text(43, 809, "RootLens AI", 14, bold, Color.WHITE);
            text(393, 810, "INCIDENT INVESTIGATION", 10, bold, Color.WHITE);
            rect(43, 53, 509, 1, LIGHT);
            text(43, 35, "Incident  /  " + incident.incidentId(), 8, regular, MUTED);
            text(498, 35, "Page " + page, 8, bold, TEAL);
            y = 752;
        }

        private void room(float height) throws IOException {
            if (y - height < 56) newPage();
        }

        private void heading(String value) throws IOException {
            room(106);
            y -= 13;
            rect(43, y - 8, 509, 26, LIGHT);
            text(51, y, value, 11, bold, TEAL);
            y -= 27;
        }

        // Measure each code point, wrap long identifiers and escape missing glyphs.
        private void block(String value, float size, PDType0Font font, Color color) throws IOException {
            String input = Objects.toString(value, "Unavailable").strip();
            for (String paragraph : input.split("\\R")) {
                StringBuilder line = new StringBuilder();
                float width = 0;
                for (String raw : paragraph.split("\\s+")) {
                    StringBuilder word = new StringBuilder();
                    for (int cp : raw.codePoints().toArray()) {
                        String glyph = Character.toString(cp);
                        try {
                            if (Character.isISOControl(cp)) throw new IllegalArgumentException();
                            font.getStringWidth(glyph);
                            word.append(glyph);
                        } catch (IllegalArgumentException unsupported) {
                            word.append("[U+").append(Integer.toHexString(cp).toUpperCase(Locale.ROOT)).append(']');
                        }
                    }
                    float wordWidth = font.getStringWidth(" " + word) * size / 1000;
                    if (line.length() > 0 && width + wordWidth > 507) {
                        printLine(line, size, font, color);
                        width = 0;
                    }
                    if (line.length() > 0) {
                        line.append(' ');
                        width += font.getStringWidth(" ") * size / 1000;
                    }
                    for (int cp : word.toString().codePoints().toArray()) {
                        float w = font.getStringWidth(Character.toString(cp)) * size / 1000;
                        if (width + w > 507 && line.length() > 0) {
                            printLine(line, size, font, color);
                            width = 0;
                        }
                        line.appendCodePoint(cp);
                        width += w;
                    }
                }
                if (line.length() > 0) printLine(line, size, font, color);
            }
            y -= 5;
        }

        private void printLine(StringBuilder line, float size, PDType0Font font, Color color)
                throws IOException {
            room(size + 4);
            text(43, y, line.toString(), size, font, color);
            line.setLength(0);
            y -= size + 4;
        }

        private void rect(float x, float y, float w, float h, Color color) throws IOException {
            out.setNonStrokingColor(color);
            out.addRect(x, y, w, h);
            out.fill();
        }

        private void text(float x, float y, String value, float size, PDType0Font font, Color color)
                throws IOException {
            out.beginText();
            out.setNonStrokingColor(color);
            out.setFont(font, size);
            out.newLineAtOffset(x, y);
            out.showText(value);
            out.endText();
        }

        @Override
        public void close() throws IOException {
            if (out != null) {
                out.close();
                out = null;
            }
        }
    }
}
