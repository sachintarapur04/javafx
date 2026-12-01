package com.quizgen.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Centralized application configuration for Gemini API model selection and endpoint construction.
 */
public final class AppConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(AppConfig.class);

    public static final String DEFAULT_GEMINI_MODEL = "gemini-2.5-flash";
    public static final String GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";
    public static final Path DEFAULT_DOT_ENV_PATH = Path.of(".env");

    private AppConfig() {
    }

    /**
     * Resolves the Gemini model from the {@code GEMINI_MODEL} environment variable or {@code .env},
     * falling back to {@link #DEFAULT_GEMINI_MODEL} ({@code gemini-2.5-flash}) if unset or blank.
     */
    public static String getGeminiModel() {
        return getGeminiModel(DEFAULT_DOT_ENV_PATH);
    }

    /**
     * Resolves the Gemini model using {@code GEMINI_MODEL} environment variable first,
     * then the given {@code .env} file, and finally {@link #DEFAULT_GEMINI_MODEL}.
     */
    public static String getGeminiModel(Path dotEnvPath) {
        return getGeminiModel(System.getenv("GEMINI_MODEL"), dotEnvPath);
    }

    /**
     * Resolves the Gemini model from an explicit environment value, {@code .env} fallback,
     * or {@link #DEFAULT_GEMINI_MODEL}.
     */
    public static String getGeminiModel(String envModelValue, Path dotEnvPath) {
        if (envModelValue != null && !envModelValue.isBlank()) {
            return normalizeModelName(envModelValue);
        }
        String dotEnvModel = readDotEnvValue(dotEnvPath, "GEMINI_MODEL");
        if (!dotEnvModel.isBlank()) {
            return normalizeModelName(dotEnvModel);
        }
        return DEFAULT_GEMINI_MODEL;
    }

    /**
     * Strips any leading {@code models/} prefix and whitespace from a Gemini model identifier.
     */
    public static String normalizeModelName(String rawModel) {
        if (rawModel == null || rawModel.isBlank()) {
            return DEFAULT_GEMINI_MODEL;
        }
        String trimmed = rawModel.trim();
        if (trimmed.startsWith("models/")) {
            trimmed = trimmed.substring("models/".length()).trim();
        }
        return trimmed.isEmpty() ? DEFAULT_GEMINI_MODEL : trimmed;
    }

    /**
     * Builds the {@code generateContent} endpoint URL for the specified base URL and model name:
     * {@code https://generativelanguage.googleapis.com/v1beta/models/<model>:generateContent}.
     */
    public static String buildGenerateContentUrl(String baseUrl, String modelName) {
        String normalizedBase = normalizeModelsBaseUrl(baseUrl);
        String normalizedModel = normalizeModelName(modelName);
        return normalizedBase + "/" + normalizedModel + ":generateContent";
    }

    /**
     * Builds the Gemini models list endpoint URL (e.g. {@code https://generativelanguage.googleapis.com/v1beta/models}).
     */
    public static String buildModelsListUrl(String baseUrl) {
        return normalizeModelsBaseUrl(baseUrl);
    }

    private static String normalizeModelsBaseUrl(String baseUrl) {
        String effective = (baseUrl == null || baseUrl.isBlank()) ? GEMINI_API_BASE_URL : baseUrl.trim();
        while (effective.endsWith("/")) {
            effective = effective.substring(0, effective.length() - 1);
        }
        return effective;
    }

    /**
     * Reads a key from a {@code .env} file safely, returning an empty string if absent.
     */
    public static String readDotEnvValue(Path filePath, String keyName) {
        if (filePath == null || keyName == null || !Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            return "";
        }
        try {
            List<String> lines = Files.readAllLines(filePath, StandardCharsets.UTF_8);
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring("export ".length()).trim();
                }
                int eqIdx = line.indexOf('=');
                if (eqIdx <= 0) {
                    continue;
                }
                String k = line.substring(0, eqIdx).trim();
                if (!keyName.equals(k)) {
                    continue;
                }
                String v = line.substring(eqIdx + 1).trim();
                if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                    if (v.length() >= 2) {
                        v = v.substring(1, v.length() - 1);
                    }
                }
                return v.trim();
            }
        } catch (IOException e) {
            LOGGER.warn("Unable to read .env file at {}: {}", filePath, e.getMessage());
        }
        return "";
    }
}
