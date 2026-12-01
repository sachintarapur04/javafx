package com.quizgen.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Represents a single multiple-choice question generated from study notes,
 * including its options, correct answer index, explanation, metadata, and the user's selection.
 */
public class Question {

    public static final int UNANSWERED_INDEX = -1;

    private String questionText;
    private List<String> options;
    private int correctOptionIndex;
    private String explanation;
    private String difficulty;
    private String topicTag;
    private int userSelectedIndex;

    public Question() {
        this.options = new ArrayList<>();
        this.correctOptionIndex = 0;
        this.userSelectedIndex = UNANSWERED_INDEX;
        this.difficulty = "Medium";
        this.topicTag = "General";
        this.explanation = "";
        this.questionText = "";
    }

    public Question(String questionText,
                    List<String> options,
                    int correctOptionIndex,
                    String explanation,
                    String difficulty,
                    String topicTag) {
        this(questionText, options, correctOptionIndex, explanation, difficulty, topicTag, UNANSWERED_INDEX);
    }

    public Question(String questionText,
                    List<String> options,
                    int correctOptionIndex,
                    String explanation,
                    String difficulty,
                    String topicTag,
                    int userSelectedIndex) {
        this.questionText = questionText != null ? questionText.trim() : "";
        this.options = options != null ? new ArrayList<>(options) : new ArrayList<>();
        this.correctOptionIndex = correctOptionIndex;
        this.explanation = explanation != null ? explanation.trim() : "";
        this.difficulty = (difficulty != null && !difficulty.isBlank()) ? difficulty.trim() : "Medium";
        this.topicTag = (topicTag != null && !topicTag.isBlank()) ? topicTag.trim() : "General";
        this.userSelectedIndex = userSelectedIndex;
    }

    public String getQuestionText() {
        return questionText;
    }

    public void setQuestionText(String questionText) {
        this.questionText = questionText != null ? questionText.trim() : "";
    }

    public List<String> getOptions() {
        return Collections.unmodifiableList(options);
    }

    public void setOptions(List<String> options) {
        this.options = options != null ? new ArrayList<>(options) : new ArrayList<>();
    }

    public int getCorrectOptionIndex() {
        return correctOptionIndex;
    }

    public void setCorrectOptionIndex(int correctOptionIndex) {
        this.correctOptionIndex = correctOptionIndex;
    }

    public String getExplanation() {
        return explanation;
    }

    public void setExplanation(String explanation) {
        this.explanation = explanation != null ? explanation.trim() : "";
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = (difficulty != null && !difficulty.isBlank()) ? difficulty.trim() : "Medium";
    }

    public String getTopicTag() {
        return topicTag;
    }

    public void setTopicTag(String topicTag) {
        this.topicTag = (topicTag != null && !topicTag.isBlank()) ? topicTag.trim() : "General";
    }

    public int getUserSelectedIndex() {
        return userSelectedIndex;
    }

    public void setUserSelectedIndex(int userSelectedIndex) {
        this.userSelectedIndex = userSelectedIndex;
    }

    /**
     * Returns true if the user selected a valid option for this question.
     */
    public boolean isAnswered() {
        return userSelectedIndex >= 0 && userSelectedIndex < options.size();
    }

    /**
     * Returns true if the user's selected option matches the correct option index.
     */
    public boolean isCorrect() {
        return isAnswered() && userSelectedIndex == correctOptionIndex;
    }

    /**
     * Returns true if the question was skipped or unanswered.
     */
    public boolean isSkipped() {
        return !isAnswered();
    }

    /**
     * Returns the text of the correct option, or an empty string if the index is out of bounds.
     */
    public String getCorrectOptionText() {
        if (correctOptionIndex >= 0 && correctOptionIndex < options.size()) {
            return options.get(correctOptionIndex);
        }
        return "";
    }

    /**
     * Returns the text of the user-selected option, or an empty string if unanswered.
     */
    public String getUserSelectedOptionText() {
        if (isAnswered()) {
            return options.get(userSelectedIndex);
        }
        return "";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Question that)) return false;
        return correctOptionIndex == that.correctOptionIndex
                && userSelectedIndex == that.userSelectedIndex
                && Objects.equals(questionText, that.questionText)
                && Objects.equals(options, that.options)
                && Objects.equals(explanation, that.explanation)
                && Objects.equals(difficulty, that.difficulty)
                && Objects.equals(topicTag, that.topicTag);
    }

    @Override
    public int hashCode() {
        return Objects.hash(questionText, options, correctOptionIndex, explanation, difficulty, topicTag, userSelectedIndex);
    }

    @Override
    public String toString() {
        return "Question{" +
                "questionText='" + questionText + '\'' +
                ", optionsCount=" + options.size() +
                ", correctOptionIndex=" + correctOptionIndex +
                ", difficulty='" + difficulty + '\'' +
                ", topicTag='" + topicTag + '\'' +
                ", userSelectedIndex=" + userSelectedIndex +
                '}';
    }
}
