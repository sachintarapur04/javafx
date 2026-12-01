package com.quizgen.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Represents the complete outcome of a completed quiz attempt, including aggregate metrics,
 * generation mode metadata, timestamp, and the full list of attempted questions.
 */
public class QuizResult {

    private long id;
    private String quizTitle;
    private QuizConfig.GenerationMode generationMode;
    private int totalQuestions;
    private int correctAnswers;
    private int wrongAnswers;
    private int skippedAnswers;
    private double scorePercentage;
    private int timeTakenSeconds;
    private LocalDateTime timestamp;
    private List<Question> questions;

    public QuizResult() {
        this.id = 0L;
        this.quizTitle = "Untitled Quiz";
        this.generationMode = QuizConfig.GenerationMode.OFFLINE_NLP;
        this.timestamp = LocalDateTime.now();
        this.questions = new ArrayList<>();
    }

    public QuizResult(long id,
                      String quizTitle,
                      QuizConfig.GenerationMode generationMode,
                      int totalQuestions,
                      int correctAnswers,
                      int wrongAnswers,
                      int skippedAnswers,
                      double scorePercentage,
                      int timeTakenSeconds,
                      LocalDateTime timestamp,
                      List<Question> questions) {
        this.id = id;
        this.quizTitle = (quizTitle != null && !quizTitle.isBlank()) ? quizTitle.trim() : "Untitled Quiz";
        this.generationMode = generationMode != null ? generationMode : QuizConfig.GenerationMode.OFFLINE_NLP;
        this.totalQuestions = Math.max(0, totalQuestions);
        this.correctAnswers = Math.max(0, correctAnswers);
        this.wrongAnswers = Math.max(0, wrongAnswers);
        this.skippedAnswers = Math.max(0, skippedAnswers);
        this.scorePercentage = clampPercentage(scorePercentage);
        this.timeTakenSeconds = Math.max(0, timeTakenSeconds);
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.questions = questions != null ? new ArrayList<>(questions) : new ArrayList<>();
    }

    /**
     * Computes a {@link QuizResult} directly from a list of answered {@link Question} items.
     */
    public static QuizResult fromQuestions(String quizTitle,
                                           QuizConfig.GenerationMode generationMode,
                                           List<Question> questions,
                                           int timeTakenSeconds) {
        List<Question> safeQuestions = questions != null ? new ArrayList<>(questions) : new ArrayList<>();
        int total = safeQuestions.size();
        int correct = 0;
        int wrong = 0;
        int skipped = 0;

        for (Question q : safeQuestions) {
            if (q == null || q.isSkipped()) {
                skipped++;
            } else if (q.isCorrect()) {
                correct++;
            } else {
                wrong++;
            }
        }

        double percentage = total > 0 ? (correct * 100.0) / total : 0.0;
        double roundedPercentage = Math.round(percentage * 100.0) / 100.0;

        return new QuizResult(
                0L,
                quizTitle,
                generationMode,
                total,
                correct,
                wrong,
                skipped,
                roundedPercentage,
                timeTakenSeconds,
                LocalDateTime.now(),
                safeQuestions
        );
    }

    private static double clampPercentage(double value) {
        if (Double.isNaN(value) || value < 0.0) {
            return 0.0;
        }
        return Math.min(100.0, value);
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getQuizTitle() {
        return quizTitle;
    }

    public void setQuizTitle(String quizTitle) {
        this.quizTitle = (quizTitle != null && !quizTitle.isBlank()) ? quizTitle.trim() : "Untitled Quiz";
    }

    public QuizConfig.GenerationMode getGenerationMode() {
        return generationMode;
    }

    public void setGenerationMode(QuizConfig.GenerationMode generationMode) {
        this.generationMode = generationMode != null ? generationMode : QuizConfig.GenerationMode.OFFLINE_NLP;
    }

    public int getTotalQuestions() {
        return totalQuestions;
    }

    public void setTotalQuestions(int totalQuestions) {
        this.totalQuestions = Math.max(0, totalQuestions);
    }

    public int getCorrectAnswers() {
        return correctAnswers;
    }

    public void setCorrectAnswers(int correctAnswers) {
        this.correctAnswers = Math.max(0, correctAnswers);
    }

    public int getWrongAnswers() {
        return wrongAnswers;
    }

    public void setWrongAnswers(int wrongAnswers) {
        this.wrongAnswers = Math.max(0, wrongAnswers);
    }

    public int getSkippedAnswers() {
        return skippedAnswers;
    }

    public void setSkippedAnswers(int skippedAnswers) {
        this.skippedAnswers = Math.max(0, skippedAnswers);
    }

    public double getScorePercentage() {
        return scorePercentage;
    }

    public void setScorePercentage(double scorePercentage) {
        this.scorePercentage = clampPercentage(scorePercentage);
    }

    public int getTimeTakenSeconds() {
        return timeTakenSeconds;
    }

    public void setTimeTakenSeconds(int timeTakenSeconds) {
        this.timeTakenSeconds = Math.max(0, timeTakenSeconds);
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
    }

    public List<Question> getQuestions() {
        return Collections.unmodifiableList(questions);
    }

    public void setQuestions(List<Question> questions) {
        this.questions = questions != null ? new ArrayList<>(questions) : new ArrayList<>();
    }

    /**
     * Returns formatted elapsed duration as MM:SS.
     */
    public String getFormattedTimeTaken() {
        int minutes = timeTakenSeconds / 60;
        int seconds = timeTakenSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof QuizResult that)) return false;
        return id == that.id
                && totalQuestions == that.totalQuestions
                && correctAnswers == that.correctAnswers
                && wrongAnswers == that.wrongAnswers
                && skippedAnswers == that.skippedAnswers
                && Double.compare(that.scorePercentage, scorePercentage) == 0
                && timeTakenSeconds == that.timeTakenSeconds
                && Objects.equals(quizTitle, that.quizTitle)
                && generationMode == that.generationMode
                && Objects.equals(timestamp, that.timestamp)
                && Objects.equals(questions, that.questions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, quizTitle, generationMode, totalQuestions, correctAnswers,
                wrongAnswers, skippedAnswers, scorePercentage, timeTakenSeconds, timestamp, questions);
    }

    @Override
    public String toString() {
        return "QuizResult{" +
                "id=" + id +
                ", quizTitle='" + quizTitle + '\'' +
                ", generationMode=" + generationMode +
                ", scorePercentage=" + scorePercentage +
                ", correctAnswers=" + correctAnswers +
                "/" + totalQuestions +
                ", timeTakenSeconds=" + timeTakenSeconds +
                ", timestamp=" + timestamp +
                '}';
    }
}
