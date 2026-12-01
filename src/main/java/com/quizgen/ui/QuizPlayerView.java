package com.quizgen.ui;

import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import com.quizgen.model.QuizResult;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Interactive JavaFX Quiz Player featuring a live {@link Timeline} countdown timer,
 * styled {@link RadioButton} option cards, flag-for-review bookmarks, and a color-coded
 * quick-jump question navigator strip.
 */
public class QuizPlayerView extends ScrollPane {

    private final String quizTitle;
    private final QuizConfig config;
    private final List<Question> questions;
    private final Consumer<QuizResult> onQuizSubmitted;

    private final Set<Integer> flaggedIndices;
    private final List<Button> paletteButtons;
    private final List<HBox> optionCards;
    private final List<RadioButton> optionRadios;
    private final ToggleGroup optionsToggleGroup;

    private int currentIndex;
    private int elapsedSeconds;
    private int remainingSeconds;
    private boolean submitted;
    private Timeline timerTimeline;

    private final Label questionCounterLabel;
    private final Label answeredProgressLabel;
    private final ProgressBar progressBar;
    private final Label timerLabel;

    private final Label topicBadge;
    private final Label difficultyBadge;
    private final ToggleButton flagButton;
    private final Label questionTextLabel;
    private final VBox optionsContainer;
    private final Button clearSelectionBtn;

    private final FlowPane paletteFlow;
    private final Button prevButton;
    private final Button nextButton;
    private final Button submitButton;

    public QuizPlayerView(String quizTitle,
                          QuizConfig config,
                          List<Question> sourceQuestions,
                          Consumer<QuizResult> onQuizSubmitted) {
        this.quizTitle = (quizTitle != null && !quizTitle.isBlank()) ? quizTitle.trim() : "Study Notes Quiz";
        this.config = config != null ? config : new QuizConfig();
        this.questions = cloneQuestionsClean(sourceQuestions);
        this.onQuizSubmitted = onQuizSubmitted;

        this.flaggedIndices = new HashSet<>();
        this.paletteButtons = new ArrayList<>();
        this.optionCards = new ArrayList<>();
        this.optionRadios = new ArrayList<>();
        this.optionsToggleGroup = new ToggleGroup();

        this.currentIndex = 0;
        this.elapsedSeconds = 0;
        this.remainingSeconds = this.config.isTimed() ? this.config.getTimeLimitSeconds() : 0;
        this.submitted = false;

        this.questionCounterLabel = new Label();
        this.answeredProgressLabel = new Label();
        this.progressBar = new ProgressBar(0.0);
        this.timerLabel = new Label();

        this.topicBadge = new Label();
        this.difficultyBadge = new Label();
        this.flagButton = new ToggleButton("⚑  Flag for Review");
        this.questionTextLabel = new Label();
        this.optionsContainer = new VBox(12);
        this.clearSelectionBtn = new Button("Clear Selection");

        this.paletteFlow = new FlowPane(8, 8);
        this.prevButton = new Button("← Previous");
        this.nextButton = new Button("Next →");
        this.submitButton = new Button("Submit Quiz");

        buildLayout();
        wireEvents();
        renderCurrentQuestion();
        startTimer();
    }

    private List<Question> cloneQuestionsClean(List<Question> source) {
        List<Question> copies = new ArrayList<>();
        if (source != null) {
            for (Question q : source) {
                if (q != null) {
                    copies.add(new Question(
                            q.getQuestionText(),
                            q.getOptions(),
                            q.getCorrectOptionIndex(),
                            q.getExplanation(),
                            q.getDifficulty(),
                            q.getTopicTag(),
                            Question.UNANSWERED_INDEX
                    ));
                }
            }
        }
        return copies;
    }

    private void buildLayout() {
        setFitToWidth(true);
        getStyleClass().add("page-scroll");

        VBox page = new VBox(20);
        page.getStyleClass().add("page-container");

        page.getChildren().addAll(
                buildTopHeaderCard(),
                buildQuestionAndOptionsCard(),
                buildPaletteCard(),
                buildBottomControlsBar()
        );

        setContent(page);
    }

    private VBox buildTopHeaderCard() {
        VBox headerCard = new VBox(12);
        headerCard.getStyleClass().add("card");

        HBox topRow = new HBox(12);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label titleLabel = new Label(quizTitle);
        titleLabel.getStyleClass().add("section-title");

        boolean isOnline = config.getGenerationMode() == QuizConfig.GenerationMode.ONLINE_AI;
        Label modeBadge = new Label(isOnline ? "ONLINE AI" : "OFFLINE NLP");
        modeBadge.getStyleClass().addAll("badge-pill", isOnline ? "badge-indigo" : "badge-emerald");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        questionCounterLabel.getStyleClass().addAll("badge-pill", "badge-slate");
        timerLabel.getStyleClass().add("timer-pill");
        updateTimerLabel();

        topRow.getChildren().addAll(titleLabel, modeBadge, spacer, questionCounterLabel, timerLabel);

        HBox progressRow = new HBox(14);
        progressRow.setAlignment(Pos.CENTER_LEFT);
        progressBar.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(progressBar, Priority.ALWAYS);
        answeredProgressLabel.getStyleClass().add("muted-label");
        progressRow.getChildren().addAll(progressBar, answeredProgressLabel);

        headerCard.getChildren().addAll(topRow, progressRow);
        return headerCard;
    }

    private VBox buildQuestionAndOptionsCard() {
        VBox qCard = new VBox(18);
        qCard.getStyleClass().add("card");

        HBox metaRow = new HBox(10);
        metaRow.setAlignment(Pos.CENTER_LEFT);

        topicBadge.getStyleClass().addAll("badge-pill", "badge-indigo");
        difficultyBadge.getStyleClass().addAll("badge-pill", "badge-slate");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        flagButton.getStyleClass().add("flag-toggle-btn");

        metaRow.getChildren().addAll(topicBadge, difficultyBadge, spacer, flagButton);

        questionTextLabel.setWrapText(true);
        questionTextLabel.getStyleClass().add("question-prompt");

        HBox optionsFooter = new HBox();
        optionsFooter.setAlignment(Pos.CENTER_RIGHT);
        clearSelectionBtn.getStyleClass().add("ghost-btn");
        optionsFooter.getChildren().add(clearSelectionBtn);

        qCard.getChildren().addAll(metaRow, questionTextLabel, optionsContainer, optionsFooter);
        return qCard;
    }

    private VBox buildPaletteCard() {
        VBox paletteCard = new VBox(12);
        paletteCard.getStyleClass().add("card");

        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);

        Label paletteTitle = new Label("Question Navigator");
        paletteTitle.getStyleClass().add("field-label");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label answeredLegend = new Label("● Answered");
        answeredLegend.setStyle("-fx-text-fill: #047857; -fx-font-size: 12px; -fx-font-weight: 600;");
        Label flaggedLegend = new Label("● Flagged");
        flaggedLegend.setStyle("-fx-text-fill: #C2410C; -fx-font-size: 12px; -fx-font-weight: 600;");
        Label unansweredLegend = new Label("● Unanswered");
        unansweredLegend.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: 600;");

        header.getChildren().addAll(paletteTitle, spacer, answeredLegend, flaggedLegend, unansweredLegend);

        paletteButtons.clear();
        paletteFlow.getChildren().clear();
        for (int i = 0; i < questions.size(); i++) {
            final int targetIdx = i;
            Button navBtn = new Button(String.valueOf(i + 1));
            navBtn.getStyleClass().add("palette-btn");
            navBtn.setOnAction(e -> jumpToQuestion(targetIdx));
            paletteButtons.add(navBtn);
            paletteFlow.getChildren().add(navBtn);
        }

        paletteCard.getChildren().addAll(header, paletteFlow);
        return paletteCard;
    }

    private HBox buildBottomControlsBar() {
        HBox bar = new HBox(12);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(4, 0, 8, 0));

        prevButton.getStyleClass().add("secondary-btn");
        nextButton.getStyleClass().add("secondary-btn");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        submitButton.getStyleClass().add("primary-btn");

        bar.getChildren().addAll(prevButton, nextButton, spacer, submitButton);
        return bar;
    }

    private void wireEvents() {
        flagButton.setOnAction(e -> {
            if (flagButton.isSelected()) {
                flaggedIndices.add(currentIndex);
            } else {
                flaggedIndices.remove(currentIndex);
            }
            refreshPaletteAndProgress();
        });

        clearSelectionBtn.setOnAction(e -> {
            if (!questions.isEmpty()) {
                questions.get(currentIndex).setUserSelectedIndex(Question.UNANSWERED_INDEX);
                optionsToggleGroup.selectToggle(null);
                refreshOptionCardStyles();
                refreshPaletteAndProgress();
            }
        });

        prevButton.setOnAction(e -> {
            if (currentIndex > 0) {
                jumpToQuestion(currentIndex - 1);
            }
        });

        nextButton.setOnAction(e -> {
            if (currentIndex < questions.size() - 1) {
                jumpToQuestion(currentIndex + 1);
            }
        });

        submitButton.setOnAction(e -> confirmAndSubmitQuiz());
    }

    private void jumpToQuestion(int index) {
        if (index >= 0 && index < questions.size()) {
            this.currentIndex = index;
            renderCurrentQuestion();
        }
    }

    private void renderCurrentQuestion() {
        if (questions.isEmpty()) {
            return;
        }
        Question q = questions.get(currentIndex);

        questionCounterLabel.setText("Question " + (currentIndex + 1) + " of " + questions.size());
        topicBadge.setText(q.getTopicTag());
        difficultyBadge.setText(q.getDifficulty());
        questionTextLabel.setText(q.getQuestionText());

        flagButton.setSelected(flaggedIndices.contains(currentIndex));
        flagButton.setText(flagButton.isSelected() ? "⚑  Flagged for Review" : "⚑  Flag for Review");

        // Rebuild interactive option cards for current question
        optionsContainer.getChildren().clear();
        optionCards.clear();
        optionRadios.clear();
        optionsToggleGroup.getToggles().clear();

        List<String> options = q.getOptions();
        for (int i = 0; i < options.size(); i++) {
            final int optionIdx = i;
            char letter = (char) ('A' + i);

            HBox card = new HBox(12);
            card.getStyleClass().add("option-card");
            card.setAlignment(Pos.CENTER_LEFT);

            Label letterBadge = new Label(String.valueOf(letter));
            letterBadge.getStyleClass().add("option-letter-badge");

            RadioButton radio = new RadioButton(options.get(i));
            radio.setToggleGroup(optionsToggleGroup);
            radio.setWrapText(true);
            radio.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(radio, Priority.ALWAYS);

            if (q.getUserSelectedIndex() == optionIdx) {
                radio.setSelected(true);
            }

            radio.setOnAction(e -> selectOption(optionIdx));
            card.setOnMouseClicked(e -> {
                radio.setSelected(true);
                selectOption(optionIdx);
            });

            optionCards.add(card);
            optionRadios.add(radio);
            card.getChildren().addAll(letterBadge, radio);
            optionsContainer.getChildren().add(card);
        }

        prevButton.setDisable(currentIndex == 0);
        nextButton.setDisable(currentIndex >= questions.size() - 1);

        refreshOptionCardStyles();
        refreshPaletteAndProgress();
    }

    private void selectOption(int optionIdx) {
        if (submitted) {
            return;
        }
        questions.get(currentIndex).setUserSelectedIndex(optionIdx);
        refreshOptionCardStyles();
        refreshPaletteAndProgress();
    }

    private void refreshOptionCardStyles() {
        int selected = questions.isEmpty() ? Question.UNANSWERED_INDEX : questions.get(currentIndex).getUserSelectedIndex();
        for (int i = 0; i < optionCards.size(); i++) {
            HBox card = optionCards.get(i);
            card.getStyleClass().remove("option-card-selected");
            if (i == selected) {
                card.getStyleClass().add("option-card-selected");
            }
        }
        clearSelectionBtn.setDisable(selected == Question.UNANSWERED_INDEX);
    }

    private void refreshPaletteAndProgress() {
        int answeredCount = 0;
        for (int i = 0; i < questions.size(); i++) {
            boolean isAnswered = questions.get(i).isAnswered();
            boolean isFlagged = flaggedIndices.contains(i);
            if (isAnswered) {
                answeredCount++;
            }

            Button btn = paletteButtons.get(i);
            btn.getStyleClass().removeAll(
                    "palette-btn-answered",
                    "palette-btn-unanswered",
                    "palette-btn-flagged",
                    "palette-btn-current"
            );

            if (isFlagged) {
                btn.getStyleClass().add("palette-btn-flagged");
                btn.setText((i + 1) + " ⚑");
            } else if (isAnswered) {
                btn.getStyleClass().add("palette-btn-answered");
                btn.setText(String.valueOf(i + 1));
            } else {
                btn.getStyleClass().add("palette-btn-unanswered");
                btn.setText(String.valueOf(i + 1));
            }

            if (i == currentIndex) {
                btn.getStyleClass().add("palette-btn-current");
            }
        }

        flagButton.setText(flagButton.isSelected() ? "⚑  Flagged for Review" : "⚑  Flag for Review");
        double progress = questions.isEmpty() ? 0.0 : (double) answeredCount / questions.size();
        progressBar.setProgress(progress);
        answeredProgressLabel.setText(answeredCount + " / " + questions.size() + " Answered");
    }

    private void startTimer() {
        stopTimer();
        timerTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> onTimerTick()));
        timerTimeline.setCycleCount(Animation.INDEFINITE);
        timerTimeline.play();
    }

    private void onTimerTick() {
        if (submitted) {
            stopTimer();
            return;
        }
        elapsedSeconds++;
        if (config.isTimed()) {
            remainingSeconds = Math.max(0, remainingSeconds - 1);
            updateTimerLabel();
            if (remainingSeconds == 0) {
                stopTimer();
                finalizeAndSubmit();
            }
        } else {
            updateTimerLabel();
        }
    }

    private void updateTimerLabel() {
        timerLabel.getStyleClass().removeAll("timer-pill-warning", "timer-pill-danger");
        if (config.isTimed()) {
            timerLabel.setText("⏳  " + formatSeconds(remainingSeconds));
            if (remainingSeconds <= 15) {
                timerLabel.getStyleClass().add("timer-pill-danger");
            } else if (remainingSeconds <= 60) {
                timerLabel.getStyleClass().add("timer-pill-warning");
            }
        } else {
            timerLabel.setText("⏱  " + formatSeconds(elapsedSeconds) + " (Untimed)");
        }
    }

    private void confirmAndSubmitQuiz() {
        if (submitted) {
            return;
        }
        int answered = 0;
        for (Question q : questions) {
            if (q.isAnswered()) {
                answered++;
            }
        }
        int unanswered = questions.size() - answered;
        int flagged = flaggedIndices.size();

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Submit Quiz");
        alert.setHeaderText("Ready to submit \"" + quizTitle + "\"?");
        alert.setContentText(String.format(
                "Answered: %d of %d%nUnanswered (Skipped): %d%nFlagged for Review: %d%n%nYou cannot change answers after submitting.",
                answered, questions.size(), unanswered, flagged
        ));
        if (getScene() != null && getScene().getWindow() != null) {
            alert.initOwner(getScene().getWindow());
        }

        ButtonType submitBtnType = new ButtonType("Submit Quiz", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelBtnType = new ButtonType("Continue Quiz", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(submitBtnType, cancelBtnType);

        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isPresent() && choice.get() == submitBtnType) {
            finalizeAndSubmit();
        }
    }

    private void finalizeAndSubmit() {
        if (submitted) {
            return;
        }
        submitted = true;
        stopTimer();

        QuizResult result = QuizResult.fromQuestions(
                quizTitle,
                config.getGenerationMode(),
                questions,
                elapsedSeconds
        );
        if (onQuizSubmitted != null) {
            onQuizSubmitted.accept(result);
        }
    }

    /**
     * Stops the internal {@link Timeline} timer cleanly when navigating away or closing the app.
     */
    public void stopTimer() {
        if (timerTimeline != null) {
            timerTimeline.stop();
            timerTimeline = null;
        }
    }

    private static String formatSeconds(int totalSeconds) {
        int mins = Math.max(0, totalSeconds) / 60;
        int secs = Math.max(0, totalSeconds) % 60;
        return String.format("%02d:%02d", mins, secs);
    }
}
