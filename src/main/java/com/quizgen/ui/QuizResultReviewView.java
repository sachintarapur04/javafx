package com.quizgen.ui;

import com.quizgen.database.DatabaseManager;
import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import com.quizgen.model.QuizResult;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Post-Quiz Result &amp; Detailed Review View.
 * Automatically persists new {@link QuizResult} attempts via {@link DatabaseManager},
 * renders a rich score summary banner, question-by-question answer &amp; explanation review,
 * and supports exporting the complete quiz report to a text file.
 */
public class QuizResultReviewView extends ScrollPane {

    private static final DateTimeFormatter DISPLAY_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final QuizResult quizResult;
    private final Runnable onRetakeQuiz;
    private final Runnable onViewAnalytics;
    private final Label saveStatusLabel;

    public QuizResultReviewView(QuizResult quizResult,
                                DatabaseManager databaseManager,
                                boolean persistIfNew,
                                Runnable onRetakeQuiz,
                                Runnable onViewAnalytics) {
        this.quizResult = quizResult;
        this.onRetakeQuiz = onRetakeQuiz;
        this.onViewAnalytics = onViewAnalytics;
        this.saveStatusLabel = new Label();

        if (persistIfNew && databaseManager != null && quizResult != null && quizResult.getId() == 0L) {
            try {
                long savedId = databaseManager.saveQuizResult(quizResult);
                saveStatusLabel.setText("Saved to SQLite History (#" + savedId + ")");
                saveStatusLabel.getStyleClass().addAll("badge-pill", "badge-emerald");
            } catch (Exception ex) {
                saveStatusLabel.setText("Save failed: " + ex.getMessage());
                saveStatusLabel.getStyleClass().addAll("badge-pill", "badge-rose");
            }
        } else if (quizResult != null && quizResult.getId() > 0L) {
            saveStatusLabel.setText("Archived Attempt #" + quizResult.getId());
            saveStatusLabel.getStyleClass().addAll("badge-pill", "badge-slate");
        }

        buildLayout();
    }

    private void buildLayout() {
        setFitToWidth(true);
        getStyleClass().add("page-scroll");

        VBox page = new VBox(22);
        page.getStyleClass().add("page-container");

        page.getChildren().addAll(
                buildSummaryBanner(),
                buildQuestionReviewSection()
        );

        setContent(page);
    }

    private VBox buildSummaryBanner() {
        VBox banner = new VBox(18);
        banner.getStyleClass().add("card");

        // Top row: Title, Mode, Save Status
        HBox topRow = new HBox(10);
        topRow.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(4);
        Label title = new Label(quizResult.getQuizTitle());
        title.getStyleClass().add("page-title");

        String ts = quizResult.getTimestamp() != null
                ? quizResult.getTimestamp().format(DISPLAY_TIME_FORMATTER)
                : "";
        Label subtitle = new Label("Completed " + ts + "  •  Mode: " + quizResult.getGenerationMode().getDisplayName());
        subtitle.getStyleClass().add("muted-label");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        boolean isOnline = quizResult.getGenerationMode() == QuizConfig.GenerationMode.ONLINE_AI;
        Label modeBadge = new Label(isOnline ? "ONLINE AI" : "OFFLINE NLP");
        modeBadge.getStyleClass().addAll("badge-pill", isOnline ? "badge-indigo" : "badge-emerald");

        topRow.getChildren().addAll(titleBox, spacer, modeBadge);
        if (!saveStatusLabel.getText().isBlank()) {
            topRow.getChildren().add(saveStatusLabel);
        }

        // Middle row: Score Hero + Grade Badge + KPI Chips
        HBox metricsRow = new HBox(24);
        metricsRow.setAlignment(Pos.CENTER_LEFT);

        VBox scoreHero = new VBox(6);
        scoreHero.setAlignment(Pos.CENTER_LEFT);
        Label scoreValue = new Label(String.format("%.1f%%", quizResult.getScorePercentage()));
        scoreValue.getStyleClass().add("score-hero-value");

        Label gradeBadge = createGradeBadge(quizResult.getScorePercentage());
        scoreHero.getChildren().addAll(scoreValue, gradeBadge);

        FlowPane kpiGrid = new FlowPane(12, 12);
        kpiGrid.setPrefWrapLength(620);
        HBox.setHgrow(kpiGrid, Priority.ALWAYS);

        kpiGrid.getChildren().addAll(
                createKpiChip("Total Questions", String.valueOf(quizResult.getTotalQuestions()), "#0F172A"),
                createKpiChip("Correct", String.valueOf(quizResult.getCorrectAnswers()), "#047857"),
                createKpiChip("Wrong", String.valueOf(quizResult.getWrongAnswers()), "#DC2626"),
                createKpiChip("Skipped", String.valueOf(quizResult.getSkippedAnswers()), "#64748B"),
                createKpiChip("Time Taken", quizResult.getFormattedTimeTaken(), "#4338CA")
        );

        metricsRow.getChildren().addAll(scoreHero, kpiGrid);

        // Action Bar
        HBox actionBar = new HBox(12);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        Button exportBtn = new Button("Export Quiz & Results to TXT");
        exportBtn.getStyleClass().add("secondary-btn");
        exportBtn.setOnAction(e -> handleExportToTxt());

        Region actionSpacer = new Region();
        HBox.setHgrow(actionSpacer, Priority.ALWAYS);

        Button retakeBtn = new Button("Retake Quiz");
        retakeBtn.getStyleClass().add("secondary-btn");
        retakeBtn.setDisable(onRetakeQuiz == null || quizResult.getQuestions().isEmpty());
        retakeBtn.setOnAction(e -> {
            if (onRetakeQuiz != null) {
                onRetakeQuiz.run();
            }
        });

        Button analyticsBtn = new Button("View Analytics Dashboard");
        analyticsBtn.getStyleClass().add("primary-btn");
        analyticsBtn.setOnAction(e -> {
            if (onViewAnalytics != null) {
                onViewAnalytics.run();
            }
        });

        actionBar.getChildren().addAll(exportBtn, actionSpacer, retakeBtn, analyticsBtn);

        banner.getChildren().addAll(topRow, metricsRow, actionBar);
        return banner;
    }

    private VBox buildQuestionReviewSection() {
        VBox section = new VBox(14);

        Label reviewHeading = new Label("Question-by-Question Review");
        reviewHeading.getStyleClass().add("section-title");
        section.getChildren().add(reviewHeading);

        List<Question> questions = quizResult.getQuestions();
        if (questions.isEmpty()) {
            VBox emptyCard = new VBox(8);
            emptyCard.getStyleClass().add("card");
            Label msg = new Label("No individual question details were recorded for this attempt.");
            msg.getStyleClass().add("muted-label");
            emptyCard.getChildren().add(msg);
            section.getChildren().add(emptyCard);
            return section;
        }

        for (int i = 0; i < questions.size(); i++) {
            section.getChildren().add(buildSingleQuestionReviewCard(i, questions.get(i)));
        }
        return section;
    }

    private VBox buildSingleQuestionReviewCard(int index, Question q) {
        VBox card = new VBox(12);
        card.getStyleClass().add("card");

        // Header Row
        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);

        Label numLabel = new Label("Question " + (index + 1));
        numLabel.getStyleClass().add("field-label");

        Label topicBadge = new Label(q.getTopicTag());
        topicBadge.getStyleClass().addAll("badge-pill", "badge-indigo");

        Label diffBadge = new Label(q.getDifficulty());
        diffBadge.getStyleClass().addAll("badge-pill", "badge-slate");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label outcomeBadge = new Label();
        if (q.isSkipped()) {
            outcomeBadge.setText("— Skipped");
            outcomeBadge.getStyleClass().addAll("badge-pill", "badge-amber");
        } else if (q.isCorrect()) {
            outcomeBadge.setText("✓ Correct");
            outcomeBadge.getStyleClass().addAll("badge-pill", "badge-emerald");
        } else {
            outcomeBadge.setText("✗ Incorrect");
            outcomeBadge.getStyleClass().addAll("badge-pill", "badge-rose");
        }

        header.getChildren().addAll(numLabel, topicBadge, diffBadge, spacer, outcomeBadge);

        // Prompt
        Label prompt = new Label(q.getQuestionText());
        prompt.setWrapText(true);
        prompt.setStyle("-fx-font-size: 15px; -fx-font-weight: 600; -fx-text-fill: #0F172A;");

        // Options List
        VBox optionsBox = new VBox(8);
        List<String> options = q.getOptions();
        int userIdx = q.getUserSelectedIndex();
        int correctIdx = q.getCorrectOptionIndex();

        for (int optIdx = 0; optIdx < options.size(); optIdx++) {
            char letter = (char) ('A' + optIdx);
            HBox row = new HBox(10);
            row.getStyleClass().add("review-option");
            row.setAlignment(Pos.CENTER_LEFT);

            boolean isUserChoice = (optIdx == userIdx);
            boolean isCorrectChoice = (optIdx == correctIdx);

            if (isCorrectChoice) {
                row.getStyleClass().add("review-option-correct");
            } else if (isUserChoice) {
                row.getStyleClass().add("review-option-wrong");
            }

            Label letterLbl = new Label(letter + ".");
            letterLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #334155;");

            Label textLbl = new Label(options.get(optIdx));
            textLbl.setWrapText(true);
            HBox.setHgrow(textLbl, Priority.ALWAYS);
            textLbl.setMaxWidth(Double.MAX_VALUE);

            row.getChildren().addAll(letterLbl, textLbl);

            if (isUserChoice && isCorrectChoice) {
                Label tag = new Label("Your Answer • Correct");
                tag.getStyleClass().addAll("badge-pill", "badge-emerald");
                row.getChildren().add(tag);
            } else if (isCorrectChoice) {
                Label tag = new Label("Correct Answer");
                tag.getStyleClass().addAll("badge-pill", "badge-emerald");
                row.getChildren().add(tag);
            } else if (isUserChoice) {
                Label tag = new Label("Your Answer");
                tag.getStyleClass().addAll("badge-pill", "badge-rose");
                row.getChildren().add(tag);
            }

            optionsBox.getChildren().add(row);
        }

        // Explanation Box
        VBox explanationBox = new VBox(4);
        explanationBox.getStyleClass().add("explanation-box");
        Label expTitle = new Label("Explanation");
        expTitle.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #4338CA;");
        Label expText = new Label(
                q.getExplanation().isBlank()
                        ? "Correct answer: " + q.getCorrectOptionText()
                        : q.getExplanation()
        );
        expText.setWrapText(true);
        expText.setStyle("-fx-font-size: 13px; -fx-text-fill: #334155;");
        explanationBox.getChildren().addAll(expTitle, expText);

        card.getChildren().addAll(header, prompt, optionsBox, explanationBox);
        return card;
    }

    private Label createGradeBadge(double scorePct) {
        Label badge = new Label();
        if (scorePct >= 90.0) {
            badge.setText("Grade A+  •  Excellent");
            badge.getStyleClass().addAll("badge-pill", "badge-emerald");
        } else if (scorePct >= 80.0) {
            badge.setText("Grade A  •  Great Work");
            badge.getStyleClass().addAll("badge-pill", "badge-emerald");
        } else if (scorePct >= 70.0) {
            badge.setText("Grade B  •  Good");
            badge.getStyleClass().addAll("badge-pill", "badge-indigo");
        } else if (scorePct >= 60.0) {
            badge.setText("Grade C  •  Fair");
            badge.getStyleClass().addAll("badge-pill", "badge-amber");
        } else {
            badge.setText("Needs Review");
            badge.getStyleClass().addAll("badge-pill", "badge-rose");
        }
        return badge;
    }

    private VBox createKpiChip(String labelText, String valueText, String colorHex) {
        VBox chip = new VBox(2);
        chip.getStyleClass().add("kpi-chip");
        chip.setMinWidth(108);

        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("muted-label");

        Label val = new Label(valueText);
        val.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: " + colorHex + ";");

        chip.getChildren().addAll(lbl, val);
        return chip;
    }

    private void handleExportToTxt() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Quiz & Results");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Text Report (*.txt)", "*.txt")
        );
        String sanitizedTitle = quizResult.getQuizTitle()
                .replaceAll("[^A-Za-z0-9\\-_\\s]", "")
                .trim()
                .replaceAll("\\s+", "_");
        if (sanitizedTitle.isBlank()) {
            sanitizedTitle = "quiz_results";
        }
        chooser.setInitialFileName(sanitizedTitle + "_results.txt");

        Window owner = getScene() != null ? getScene().getWindow() : null;
        File outFile = chooser.showSaveDialog(owner);
        if (outFile == null) {
            return;
        }

        try {
            String report = buildFormattedTextReport();
            Files.writeString(outFile.toPath(), report, StandardCharsets.UTF_8);

            Alert info = new Alert(Alert.AlertType.INFORMATION);
            info.setTitle("Export Successful");
            info.setHeaderText("Quiz & Results Exported");
            info.setContentText("Saved report to:\n" + outFile.getAbsolutePath());
            if (owner != null) {
                info.initOwner(owner);
            }
            info.showAndWait();
        } catch (IOException ex) {
            Alert err = new Alert(Alert.AlertType.ERROR);
            err.setTitle("Export Failed");
            err.setHeaderText("Unable to write export file");
            err.setContentText(ex.getMessage());
            if (owner != null) {
                err.initOwner(owner);
            }
            err.showAndWait();
        }
    }

    /**
     * Generates a clean, readable plain-text report of the quiz score and all reviewed questions.
     */
    String buildFormattedTextReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("============================================================\n");
        sb.append("QUIZGEN AI - QUIZ & RESULTS REPORT\n");
        sb.append("============================================================\n");
        sb.append("Title:           ").append(quizResult.getQuizTitle()).append('\n');
        sb.append("Generation Mode: ").append(quizResult.getGenerationMode().getDisplayName()).append('\n');
        if (quizResult.getTimestamp() != null) {
            sb.append("Completed At:    ").append(quizResult.getTimestamp().format(DISPLAY_TIME_FORMATTER)).append('\n');
        }
        sb.append(String.format("Score:           %.1f%% (%d / %d correct)%n",
                quizResult.getScorePercentage(), quizResult.getCorrectAnswers(), quizResult.getTotalQuestions()));
        sb.append(String.format("Breakdown:       Correct=%d, Wrong=%d, Skipped=%d%n",
                quizResult.getCorrectAnswers(), quizResult.getWrongAnswers(), quizResult.getSkippedAnswers()));
        sb.append("Time Taken:      ").append(quizResult.getFormattedTimeTaken()).append('\n');
        sb.append("============================================================\n\n");

        List<Question> questions = quizResult.getQuestions();
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            String status = q.isSkipped() ? "SKIPPED" : (q.isCorrect() ? "CORRECT" : "INCORRECT");
            sb.append(String.format("Q%d [%s | %s] (%s)%n", i + 1, q.getTopicTag(), q.getDifficulty(), status));
            sb.append(q.getQuestionText()).append('\n');

            List<String> opts = q.getOptions();
            for (int j = 0; j < opts.size(); j++) {
                char letter = (char) ('A' + j);
                String marker = "";
                if (j == q.getCorrectOptionIndex() && j == q.getUserSelectedIndex()) {
                    marker = "  <-- [YOUR ANSWER - CORRECT]";
                } else if (j == q.getCorrectOptionIndex()) {
                    marker = "  <-- [CORRECT ANSWER]";
                } else if (j == q.getUserSelectedIndex()) {
                    marker = "  <-- [YOUR ANSWER]";
                }
                sb.append("  ").append(letter).append(") ").append(opts.get(j)).append(marker).append('\n');
            }
            sb.append("Explanation: ").append(q.getExplanation()).append("\n\n");
        }
        return sb.toString();
    }
}
