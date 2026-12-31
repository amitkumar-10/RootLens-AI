package com.rootlens.backend.knowledge.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

@Service
public class DocumentExtractionService {

    @Value("${app.knowledge.max-pages:100}")
    private int maxPages;

    @Value("${app.knowledge.max-characters:200000}")
    private int maxCharacters;

    private static final long MAX_FILE_SIZE =
            5L * 1024 * 1024;

    // Extract text from PDF
    public String extractPdf(MultipartFile file) {

        validatePdf(file);

        try {

            byte[] bytes = file.getBytes();

            // Check PDF file signature
            if (bytes.length < 5
                    || bytes[0] != '%'
                    || bytes[1] != 'P'
                    || bytes[2] != 'D'
                    || bytes[3] != 'F'
                    || bytes[4] != '-') {

                throw badRequest("Invalid PDF file");
            }

            try (PDDocument document = Loader.loadPDF(bytes)) {

                if (document.isEncrypted()) {

                    throw badRequest(
                            "Encrypted PDF files are unsupported"
                    );
                }

                if (document.getNumberOfPages() > maxPages) {

                    throw badRequest(
                            "PDF exceeds maximum page limit"
                    );
                }

                PDFTextStripper stripper =
                        new PDFTextStripper();

                stripper.setSortByPosition(true);

                LimitedTextWriter writer =
                        new LimitedTextWriter(maxCharacters);

                stripper.writeText(document, writer);

                return normalizeContent(writer.getContent());
            }

        } catch (InvalidPasswordException ex) {

            throw badRequest(
                    "Password-protected PDF files are unsupported"
            );

        } catch (ContentLimitException ex) {

            throw badRequest(
                    "Extracted content exceeds maximum length"
            );

        } catch (IOException ex) {

            throw badRequest(
                    "Unable to extract PDF content"
            );
        }
    }

    // Validate plain text
    public String extractText(String content) {

        return normalizeContent(content);
    }

    // Validate uploaded PDF
    private void validatePdf(MultipartFile file) {

        if (file == null || file.isEmpty()) {

            throw badRequest("PDF file is required");
        }

        if (file.getSize() > MAX_FILE_SIZE) {

            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PDF cannot exceed 5 MB"
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null
                || !filename.toLowerCase(Locale.ROOT)
                .endsWith(".pdf")) {

            throw badRequest("Only PDF files are allowed");
        }
    }

    // Clean and validate extracted text
    private String normalizeContent(String content) {

        if (content == null || content.isBlank()) {

            throw badRequest(
                    "No readable text found in document"
            );
        }

        if (content.length() > maxCharacters) {

            throw badRequest(
                    "Document exceeds maximum character limit"
            );
        }

        String normalized = content
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replace("\u0000", "")
                .replaceAll("\n{3,}", "\n\n")
                .strip();

        if (normalized.isBlank()) {

            throw badRequest(
                    "Document contains no usable text"
            );
        }

        return normalized;
    }

    private ResponseStatusException badRequest(
            String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // Stop extraction when character limit is exceeded
    private static class LimitedTextWriter extends Writer {

        private final int limit;

        private final StringBuilder content =
                new StringBuilder();

        LimitedTextWriter(int limit) {

            this.limit = limit;
        }

        @Override
        public void write(
                char[] buffer,
                int offset,
                int length) throws IOException {

            if (length > limit - content.length()) {

                throw new ContentLimitException();
            }

            content.append(buffer, offset, length);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        public String getContent() {

            return content.toString();
        }
    }

    private static class ContentLimitException
            extends IOException {
    }
}