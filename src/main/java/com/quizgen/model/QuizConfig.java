package com.quizgen.model;

import java.util.Objects;

/**
 * Configuration parameters controlling how a quiz is generated and administered.
 */
public class QuizConfig {

    /**
     * Quiz generation strategy selectable by the user.
     */
    public enum GenerationMode {
        ONLINE_AI("Online AI (Gemini/Groq)"),
        OFFLINE_NLP("Offline NLP Engine");

        private final String displayName;

        GenerationMode(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        /**
         * Parses a stored or display string into a {@link GenerationMode}, defaulting to {@link #OFFLINE_NLP}.
         */
        public static GenerationMode fromString(String value) {
            if (value == null || value.isBlank()) {
                return OFFLINE_NLP;
            }
            String normalized = value.trim();
            for (GenerationMode mode : values()) {
                if (mode.name().equalsIgnoreCase(normalized) || mode.displayName.equalsIgnoreCase(normalized)) {
                    return mode;
                }
            }
            return OFFLINE_NLP;
        }
    }

    public static final int DEFAULT_NUMBER_OF_QUESTIONS = 10;
    public static final String DEFAULT_DIFFICULTY = "Medium";
    public static final int DEFAULT_TIME_LIMIT_SECONDS = 300;

    private GenerationMode generationMode;
    private int numberOfQuestions;
    private String difficulty;
    private int timeLimitSeconds;
    private String apiKey;

    public QuizConfig() {
        this.generationMode = GenerationMode.OFFLINE_NLP;
        this.numberOfQuestions = DEFAULT_NUMBER_OF_QUESTIONS;
        this.difficulty = DEFAULT_DIFFICULTY;
        this.timeLimitSeconds = DEFAULT_TIME_LIMIT_SECONDS;
        this.apiKey = "";
    }

    public QuizConfig(GenerationMode generationMode,
                      int numberOfQuestions,
                      String difficulty,
                      int timeLimitSeconds,
                      String apiKey) {
        this.generationMode = generationMode != null ? generationMode : GenerationMode.OFFLINE_NLP;
        this.numberOfQuestions = Math.max(1, numberOfQuestions);
        this.difficulty = (difficulty != null && !difficulty.isBlank()) ? difficulty.trim() : DEFAULT_DIFFICULTY;
        this.timeLimitSeconds = Math.max(0, timeLimitSeconds);
        this.apiKey = apiKey != null ? apiKey.trim() : "";
    }

    public GenerationMode getGenerationMode() {
        return generationMode;
    }

    public void setGenerationMode(GenerationMode generationMode) {
        this.generationMode = generationMode != null ? generationMode : GenerationMode.OFFLINE_NLP;
    }

    public int getNumberOfQuestions() {
        return numberOfQuestions;
    }

    public void setNumberOfQuestions(int numberOfQuestions) {
        this.numberOfQuestions = Math.max(1, numberOfQuestions);
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = (difficulty != null && !difficulty.isBlank()) ? difficulty.trim() : DEFAULT_DIFFICULTY;
    }

    public int getTimeLimitSeconds() {
        return timeLimitSeconds;
    }

    public void setTimeLimitSeconds(int timeLimitSeconds) {
        this.timeLimitSeconds = Math.max(0, timeLimitSeconds);
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
    }

    /**
     * Returns true when a positive countdown timer is enabled for the quiz.
     */
    public boolean isTimed() {
        return timeLimitSeconds > 0;
    }

    /**
     * Returns true when an API key has been provided for online AI generation.
     */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * Validates this configuration before starting generation.
     *
     * @throws IllegalStateException if Online AI mode is selected without an API key.
     */
    public void validate() {
        if (numberOfQuestions <= 0) {
            throw new IllegalStateException("Number of questions must be at least 1.");
        }
        if (generationMode == GenerationMode.ONLINE_AI && !hasApiKey()) {
            throw new IllegalStateException("An API key is required when Online AI generation mode is selected.");
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof QuizConfig that)) return false;
        return numberOfQuestions == that.numberOfQuestions
                && timeLimitSeconds == that.timeLimitSeconds
                && generationMode == that.generationMode
                && Objects.equals(difficulty, that.difficulty)
                && Objects.equals(apiKey, that.apiKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(generationMode, numberOfQuestions, difficulty, timeLimitSeconds, apiKey);
    }

    @Override
    public String toString() {
        return "QuizConfig{" +
                "generationMode=" + generationMode +
                ", numberOfQuestions=" + numberOfQuestions +
                ", difficulty='" + difficulty + '\'' +
                ", timeLimitSeconds=" + timeLimitSeconds +
                ", hasApiKey=" + hasApiKey() +
                '}';
    }
}
