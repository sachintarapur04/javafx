package com.quizgen.service;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.quizgen.config.AppConfig;
import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Online AI Quiz Generator powered by Google Gemini REST API
 * using Java 11+ {@link HttpClient} and {@link Gson}.
 */
public class OnlineAiQuizService implements QuizGeneratorService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OnlineAiQuizService.class);
    private static final int HTTP_NOT_FOUND = 404;
    private static final int MAX_NOTES_CHARS = 32_000;
    private static final Pattern CODE_FENCE_PATTERN =
            Pattern.compile("^\\s*```(?:json|JSON)?\\s*\\R?(.*?)\\R?\\s*```\\s*$", Pattern.DOTALL);
    private static final Type QUESTION_LIST_TYPE = new TypeToken<List<Question>>() {}.getType();

    /**
     * Origin from which the active Gemini API key was resolved.
     */
    public enum ApiKeySource {
        UI_CONFIG,
        ENVIRONMENT,
        DOT_ENV,
        NONE
    }

    /**
     * Resolved API key paired with its source for UI status display.
     */
    public record ApiKeyResolution(String apiKey, ApiKeySource source) {
        public boolean isPresent() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    private final HttpClient httpClient;
    private final Gson gson;
    private final String modelsBaseUrl;
    private final String explicitModelOverride;
    private final Path dotEnvPath;
    private ApiKeyResolution startupKeyResolution;

    public OnlineAiQuizService() {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(20))
                        .build(),
                AppConfig.GEMINI_API_BASE_URL,
                null,
                AppConfig.DEFAULT_DOT_ENV_PATH
        );
    }

    public OnlineAiQuizService(HttpClient httpClient, String modelsBaseUrl, Path dotEnvPath) {
        this(httpClient, modelsBaseUrl, null, dotEnvPath);
    }

    public OnlineAiQuizService(HttpClient httpClient,
                               String modelsBaseUrl,
                               String explicitModelOverride,
                               Path dotEnvPath) {
        this.httpClient = httpClient;
        this.gson = new Gson();
        this.modelsBaseUrl = (modelsBaseUrl == null || modelsBaseUrl.isBlank())
                ? AppConfig.GEMINI_API_BASE_URL
                : modelsBaseUrl.trim();
        this.explicitModelOverride = (explicitModelOverride == null || explicitModelOverride.isBlank())
                ? null
                : AppConfig.normalizeModelName(explicitModelOverride);
        this.dotEnvPath = dotEnvPath;
        this.startupKeyResolution = loadDefaultApiKeyFromSystemOrEnv();
        if (this.startupKeyResolution.isPresent()) {
            LOGGER.info("Loaded GEMINI_API_KEY at startup from {}.", this.startupKeyResolution.source());
        }
    }

    /**
     * Returns the API key and source discovered at startup from {@code .env} or {@code GEMINI_API_KEY} env var.
     */
    public ApiKeyResolution getStartupApiKeyResolution() {
        return startupKeyResolution;
    }

    /**
     * Re-reads {@code GEMINI_API_KEY} from the {@code .env} file or environment.
     */
    public ApiKeyResolution reloadDefaultApiKey() {
        this.startupKeyResolution = loadDefaultApiKeyFromSystemOrEnv();
        return this.startupKeyResolution;
    }

    /**
     * Returns the active Gemini model resolved from {@code GEMINI_MODEL} or {@link AppConfig#DEFAULT_GEMINI_MODEL}.
     */
    public String getActiveModelName() {
        return explicitModelOverride != null
                ? explicitModelOverride
                : AppConfig.getGeminiModel(dotEnvPath);
    }

    /**
     * Returns the primary {@code generateContent} endpoint URL for the currently resolved model.
     */
    public String getPrimaryEndpointUrl() {
        return AppConfig.buildGenerateContentUrl(modelsBaseUrl, getActiveModelName());
    }

    @Override
    public List<Question> generateQuiz(String notesText, QuizConfig config) throws Exception {
        if (notesText == null || notesText.isBlank()) {
            throw new IllegalArgumentException("Study notes must not be empty.");
        }
        QuizConfig effectiveConfig = config != null ? config : new QuizConfig();
        String apiKey = resolveApiKey(effectiveConfig);
        if (apiKey.isBlank()) {
            throw new IllegalStateException(
                    "Gemini API key not found. Enter your API key in the configuration panel, "
                            + "set the GEMINI_API_KEY environment variable, or add GEMINI_API_KEY=... to a .env file."
            );
        }

        String preparedNotes = notesText.length() > MAX_NOTES_CHARS
                ? notesText.substring(0, MAX_NOTES_CHARS)
                : notesText;

        String prompt = buildStrictPrompt(preparedNotes, effectiveConfig);
        String requestJson = buildGeminiRequestBody(prompt);

        String targetModel = getActiveModelName();
        HttpResponse<String> primaryResponse = sendGenerateContentRequest(targetModel, apiKey, requestJson, effectiveConfig);

        if (primaryResponse.statusCode() >= 200 && primaryResponse.statusCode() < 300) {
            List<Question> parsed = parseQuestionsFromResponseBody(primaryResponse.body(), effectiveConfig);
            if (!parsed.isEmpty()) {
                LOGGER.info("Successfully generated {} questions via Gemini model {}.", parsed.size(), targetModel);
                return parsed;
            }
            throw new IOException("Gemini API (" + targetModel + ") returned no valid multiple-choice questions.");
        }

        if (primaryResponse.statusCode() == HTTP_NOT_FOUND) {
            LOGGER.warn("Gemini model '{}' returned HTTP 404. Querying models list for dynamic generateContent fallback.", targetModel);
            List<String> discoveredModels = discoverGenerateContentModels(apiKey, targetModel);
            IOException lastFallbackError = null;
            for (String candidateModel : discoveredModels) {
                HttpResponse<String> fallbackResponse =
                        sendGenerateContentRequest(candidateModel, apiKey, requestJson, effectiveConfig);
                if (fallbackResponse.statusCode() >= 200 && fallbackResponse.statusCode() < 300) {
                    List<Question> parsed = parseQuestionsFromResponseBody(fallbackResponse.body(), effectiveConfig);
                    if (!parsed.isEmpty()) {
                        LOGGER.info("Successfully generated {} questions via dynamically discovered Gemini model {}.",
                                parsed.size(), candidateModel);
                        return parsed;
                    }
                    lastFallbackError = new IOException("Discovered Gemini model (" + candidateModel
                            + ") returned no valid multiple-choice questions.");
                } else {
                    String err = extractApiErrorMessage(fallbackResponse.body());
                    lastFallbackError = new IOException("Discovered Gemini model (" + candidateModel
                            + ") failed (HTTP " + fallbackResponse.statusCode() + "): " + err);
                }
            }
            if (lastFallbackError != null) {
                throw lastFallbackError;
            }
            throw new IOException("Gemini model '" + targetModel
                    + "' returned HTTP 404 and no alternative generateContent model was available.");
        }

        String errorDetail = extractApiErrorMessage(primaryResponse.body());
        throw new IOException("Gemini API (" + targetModel
                + ") failed (HTTP " + primaryResponse.statusCode() + "): " + errorDetail);
    }

    private HttpResponse<String> sendGenerateContentRequest(String modelName,
                                                            String apiKey,
                                                            String requestJson,
                                                            QuizConfig effectiveConfig) throws IOException, InterruptedException {
        String endpointUrl = AppConfig.buildGenerateContentUrl(modelsBaseUrl, modelName);
        LOGGER.info("Sending quiz generation request to Gemini model {} (questions={}, difficulty={})",
                modelName,
                effectiveConfig.getNumberOfQuestions(),
                effectiveConfig.getDifficulty());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpointUrl))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private List<Question> parseQuestionsFromResponseBody(String responseBody, QuizConfig effectiveConfig) throws IOException {
        String rawModelText = extractCandidateText(responseBody);
        String cleanedJson = stripMarkdownCodeFences(rawModelText);
        return parseQuestionsJson(cleanedJson, effectiveConfig);
    }

    /**
     * Queries the Gemini models endpoint dynamically and returns models whose
     * {@code supportedGenerationMethods} includes {@code "generateContent"}, excluding {@code failedModel}.
     */
    List<String> discoverGenerateContentModels(String apiKey, String failedModel) throws IOException, InterruptedException {
        String modelsListUrl = AppConfig.buildModelsListUrl(modelsBaseUrl);
        HttpRequest listRequest = HttpRequest.newBuilder()
                .uri(URI.create(modelsListUrl))
                .timeout(Duration.ofSeconds(30))
                .header("x-goog-api-key", apiKey)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(listRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String detail = extractApiErrorMessage(response.body());
            throw new IOException("Failed to query Gemini models list (HTTP " + response.statusCode() + "): " + detail);
        }

        Set<String> candidates = new LinkedHashSet<>();
        try {
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            if (root.has("models") && root.get("models").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("models")) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject modelObj = element.getAsJsonObject();
                    if (!supportsGenerateContent(modelObj)) {
                        continue;
                    }
                    if (!modelObj.has("name")) {
                        continue;
                    }
                    String normalized = AppConfig.normalizeModelName(modelObj.get("name").getAsString());
                    if (!normalized.equalsIgnoreCase(failedModel)) {
                        candidates.add(normalized);
                    }
                }
            }
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new IOException("Failed to parse Gemini models list response.", e);
        }

        return new ArrayList<>(candidates);
    }

    private boolean supportsGenerateContent(JsonObject modelObj) {
        if (!modelObj.has("supportedGenerationMethods") || !modelObj.get("supportedGenerationMethods").isJsonArray()) {
            return false;
        }
        for (JsonElement methodEl : modelObj.getAsJsonArray("supportedGenerationMethods")) {
            if ("generateContent".equals(methodEl.getAsString())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the API key from {@link QuizConfig}, local {@code .env} file, or {@code GEMINI_API_KEY} env var.
     */
    public String resolveApiKey(QuizConfig config) {
        if (config != null && config.hasApiKey()) {
            return config.getApiKey().trim();
        }
        if (startupKeyResolution != null && startupKeyResolution.isPresent()) {
            return startupKeyResolution.apiKey();
        }
        ApiKeyResolution fresh = loadDefaultApiKeyFromSystemOrEnv();
        this.startupKeyResolution = fresh;
        return fresh.apiKey();
    }

    private ApiKeyResolution loadDefaultApiKeyFromSystemOrEnv() {
        String dotEnvKey = AppConfig.readDotEnvValue(dotEnvPath, "GEMINI_API_KEY");
        if (!dotEnvKey.isBlank()) {
            return new ApiKeyResolution(dotEnvKey, ApiKeySource.DOT_ENV);
        }
        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return new ApiKeyResolution(envKey.trim(), ApiKeySource.ENVIRONMENT);
        }
        return new ApiKeyResolution("", ApiKeySource.NONE);
    }

    private String buildStrictPrompt(String notesText, QuizConfig config) {
        int count = config.getNumberOfQuestions();
        String difficulty = config.getDifficulty();

        return """
                You are an expert academic assessment designer.
                Generate EXACTLY %d multiple-choice questions strictly based on the provided study notes below.
                Target difficulty level: %s.

                STRICT OUTPUT RULES:
                1. Return ONLY a valid JSON array. Do NOT include any markdown prose, headings, or commentary outside the JSON.
                2. Every object in the JSON array MUST contain these exact keys:
                   - "questionText": string (clear, unambiguous question grounded strictly in the notes)
                   - "options": array of exactly 4 distinct answer choice strings (no "A.", "B." prefixes)
                   - "correctOptionIndex": integer from 0 to 3 indicating which element of "options" is correct
                   - "explanation": string (concise, accurate explanation citing the fact from the notes)
                   - "difficulty": string ("Easy", "Medium", or "Hard")
                   - "topicTag": string (short 1 to 3 word topic label for this question)
                3. Do NOT invent facts not present in the notes.
                4. Ensure all 4 options are plausible and mutually distinct.

                STUDY NOTES:
                \"\"\"
                %s
                \"\"\"
                """.formatted(count, difficulty, notesText);
    }

    private String buildGeminiRequestBody(String prompt) {
        JsonObject textPart = new JsonObject();
        textPart.addProperty("text", prompt);

        JsonArray parts = new JsonArray();
        parts.add(textPart);

        JsonObject content = new JsonObject();
        content.add("parts", parts);

        JsonArray contents = new JsonArray();
        contents.add(content);

        JsonObject generationConfig = new JsonObject();
        generationConfig.addProperty("response_mime_type", "application/json");

        JsonObject payload = new JsonObject();
        payload.add("contents", contents);
        payload.add("generationConfig", generationConfig);

        return gson.toJson(payload);
    }

    private String extractCandidateText(String responseBody) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            if (root.has("promptFeedback")) {
                JsonObject feedback = root.getAsJsonObject("promptFeedback");
                if (feedback.has("blockReason")) {
                    throw new IOException("Gemini API blocked the prompt: " + feedback.get("blockReason").getAsString());
                }
            }
            if (!root.has("candidates") || root.getAsJsonArray("candidates").isEmpty()) {
                throw new IOException("Gemini API returned no candidates.");
            }
            JsonObject firstCandidate = root.getAsJsonArray("candidates").get(0).getAsJsonObject();
            if (!firstCandidate.has("content")) {
                throw new IOException("Gemini API candidate contained no content.");
            }
            JsonObject content = firstCandidate.getAsJsonObject("content");
            if (!content.has("parts") || content.getAsJsonArray("parts").isEmpty()) {
                throw new IOException("Gemini API candidate content contained no parts.");
            }
            StringBuilder combined = new StringBuilder();
            for (JsonElement partEl : content.getAsJsonArray("parts")) {
                JsonObject partObj = partEl.getAsJsonObject();
                if (partObj.has("text")) {
                    combined.append(partObj.get("text").getAsString());
                }
            }
            String text = combined.toString().trim();
            if (text.isEmpty()) {
                throw new IOException("Gemini API returned empty text content.");
            }
            return text;
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new IOException("Failed to parse Gemini API HTTP response wrapper.", e);
        }
    }

    private String extractApiErrorMessage(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return "Empty error response";
        }
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            if (root.has("error") && root.get("error").isJsonObject()) {
                JsonObject err = root.getAsJsonObject("error");
                if (err.has("message")) {
                    return err.get("message").getAsString();
                }
            }
        } catch (Exception ignored) {
            // Fall back to raw response snippet below
        }
        return responseBody.length() > 300 ? responseBody.substring(0, 300) + "..." : responseBody;
    }

    /**
     * Safely strips markdown code fences (e.g. {@code ```json ... ```}) and extracts
     * the JSON array payload before Gson deserialization.
     */
    static String stripMarkdownCodeFences(String rawText) {
        if (rawText == null) {
            return "[]";
        }
        String trimmed = rawText.trim();
        Matcher matcher = CODE_FENCE_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            trimmed = matcher.group(1).trim();
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceAll("^```(?:json|JSON)?\\s*", "")
                    .replaceAll("\\s*```$", "")
                    .trim();
        }

        // If the model wrapped the array with extra prose outside [ ... ], extract the outermost JSON array/object
        if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) {
            int arrayStart = trimmed.indexOf('[');
            int arrayEnd = trimmed.lastIndexOf(']');
            if (arrayStart >= 0 && arrayEnd > arrayStart) {
                trimmed = trimmed.substring(arrayStart, arrayEnd + 1);
            }
        }
        return trimmed;
    }

    private List<Question> parseQuestionsJson(String cleanedJson, QuizConfig config) throws IOException {
        try {
            JsonElement rootElement = JsonParser.parseString(cleanedJson);
            JsonElement arrayElement = rootElement;
            if (rootElement.isJsonObject()) {
                JsonObject obj = rootElement.getAsJsonObject();
                if (obj.has("questions") && obj.get("questions").isJsonArray()) {
                    arrayElement = obj.get("questions");
                }
            }

            if (!arrayElement.isJsonArray()) {
                throw new IOException("Expected a JSON array of questions from Gemini API.");
            }

            List<Question> rawList = gson.fromJson(arrayElement, QUESTION_LIST_TYPE);
            if (rawList == null) {
                return List.of();
            }

            List<Question> validated = new ArrayList<>();
            int maxCount = config.getNumberOfQuestions();
            String defaultDifficulty = "Mixed".equalsIgnoreCase(config.getDifficulty())
                    ? "Medium"
                    : config.getDifficulty();

            for (Question q : rawList) {
                if (q == null || q.getQuestionText().isBlank()) {
                    continue;
                }
                List<String> cleanOptions = new ArrayList<>();
                for (String opt : q.getOptions()) {
                    if (opt != null && !opt.isBlank()) {
                        cleanOptions.add(opt.trim());
                    }
                }
                if (cleanOptions.size() < 2) {
                    continue;
                }
                while (cleanOptions.size() > 4) {
                    cleanOptions.remove(cleanOptions.size() - 1);
                }

                int correctIdx = q.getCorrectOptionIndex();
                if (correctIdx < 0 || correctIdx >= cleanOptions.size()) {
                    correctIdx = 0;
                }

                String difficulty = q.getDifficulty().isBlank() ? defaultDifficulty : q.getDifficulty();
                String topicTag = q.getTopicTag().isBlank() ? "General" : q.getTopicTag();
                String explanation = q.getExplanation().isBlank()
                        ? "Correct answer: " + cleanOptions.get(correctIdx)
                        : q.getExplanation();

                validated.add(new Question(
                        q.getQuestionText(),
                        cleanOptions,
                        correctIdx,
                        explanation,
                        difficulty,
                        topicTag,
                        Question.UNANSWERED_INDEX
                ));

                if (validated.size() >= maxCount) {
                    break;
                }
            }
            return validated;
        } catch (JsonSyntaxException e) {
            throw new IOException("Gemini API returned malformed JSON: " + e.getMessage(), e);
        }
    }
}
