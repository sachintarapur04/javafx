package com.quizgen.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Set;

/**
 * Pure Java service for extracting, normalizing, and validating study notes
 * from {@code .txt}, {@code .md}, and {@code .pdf} files using Apache PDFBox.
 */
public class NoteParserService {

    private static final Logger LOGGER = LoggerFactory.getLogger(NoteParserService.class);
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("txt", "md", "pdf");
    private static final int MIN_CHARACTER_COUNT = 50;
    private static final int MIN_WORD_COUNT = 8;

    /**
     * Extracts text from a {@code .txt}, {@code .md}, or {@code .pdf} file,
     * normalizes whitespace, and validates that sufficient note content exists.
     *
     * @param file the input note file
     * @return cleaned and validated note text
     * @throws IOException              if reading or PDF parsing fails
     * @throws IllegalArgumentException if the file is invalid, unsupported, or lacks sufficient content
     */
    public String extractTextFromFile(File file) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("No note file was provided.");
        }
        if (!file.exists() || !file.isFile()) {
            throw new IllegalArgumentException("Selected file does not exist: " + file.getAbsolutePath());
        }
        if (!file.canRead()) {
            throw new IllegalArgumentException("Selected file is not readable: " + file.getName());
        }

        String extension = getFileExtension(file.getName());
        if (!SUPPORTED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException(
                    "Unsupported file format '." + extension + "'. Supported formats are .txt, .md, and .pdf."
            );
        }

        String rawText;
        if ("pdf".equals(extension)) {
            rawText = extractFromPdf(file);
        } else {
            rawText = extractFromPlainText(file);
        }

        LOGGER.info("Extracted {} raw characters from {}", rawText.length(), file.getName());
        return cleanAndValidateText(rawText);
    }

    /**
     * Normalizes line breaks, removes control artifacts, collapses excessive whitespace,
     * and validates that the note content is substantial enough for quiz generation.
     *
     * @param rawText raw extracted or pasted text
     * @return normalized note text
     * @throws IllegalArgumentException if the text is blank or too short
     */
    public String cleanAndValidateText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("The provided notes are empty. Please upload or paste study notes.");
        }

        // Normalize line endings and strip non-printable control characters except newline/tab
        String normalized = rawText
                .replace("\uFEFF", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", " ");

        // Normalize horizontal whitespace per line while preserving paragraph structure
        String[] lines = normalized.split("\n", -1);
        StringBuilder cleaned = new StringBuilder(normalized.length());
        int blankStreak = 0;

        for (String line : lines) {
            String trimmedLine = line.replaceAll("[ \\t\\xA0]+", " ").trim();
            if (trimmedLine.isEmpty()) {
                blankStreak++;
                if (blankStreak == 1 && cleaned.length() > 0) {
                    cleaned.append('\n');
                }
            } else {
                blankStreak = 0;
                if (cleaned.length() > 0) {
                    cleaned.append('\n');
                }
                cleaned.append(trimmedLine);
            }
        }

        String result = cleaned.toString().trim();
        if (result.length() < MIN_CHARACTER_COUNT) {
            throw new IllegalArgumentException(
                    "Notes contain too little text (" + result.length() + " characters). "
                            + "Please provide at least " + MIN_CHARACTER_COUNT + " characters of study content."
            );
        }

        int wordCount = result.split("\\s+").length;
        if (wordCount < MIN_WORD_COUNT) {
            throw new IllegalArgumentException(
                    "Notes contain too few words (" + wordCount + " words). "
                            + "Please provide at least " + MIN_WORD_COUNT + " words so meaningful questions can be generated."
            );
        }

        return result;
    }

    private String extractFromPdf(File pdfFile) throws IOException {
        try (PDDocument document = PDDocument.load(pdfFile)) {
            if (document.isEncrypted()) {
                throw new IOException("PDF file '" + pdfFile.getName() + "' is password-protected and cannot be parsed.");
            }
            if (document.getNumberOfPages() == 0) {
                throw new IllegalArgumentException("PDF file '" + pdfFile.getName() + "' contains no pages.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setAddMoreFormatting(true);
            return stripper.getText(document);
        }
    }

    private String extractFromPlainText(File textFile) throws IOException {
        byte[] bytes = Files.readAllBytes(textFile.toPath());
        CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            LOGGER.warn("File {} is not strict UTF-8; falling back to ISO-8859-1 decoding.", textFile.getName());
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    private String getFileExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot < 0 || lastDot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(lastDot + 1).toLowerCase(Locale.ROOT);
    }
}
