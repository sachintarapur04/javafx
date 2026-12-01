package com.quizgen.ui;

import com.quizgen.database.DatabaseManager;
import com.quizgen.model.QuizConfig;
import com.quizgen.model.QuizResult;
import javafx.animation.FadeTransition;
import javafx.application.Application;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URL;
import java.util.List;

/**
 * Primary JavaFX Application Shell featuring a sleek left navigation sidebar,
 * smooth {@link FadeTransition} view switching, interactive Quiz Player,
 * JavaFX Charts Analytics Dashboard, and SQLite-backed Quiz History &amp; Review.
 */
public class MainApp extends Application {

    private enum NavSection {
        GENERATE_QUIZ,
        ACTIVE_QUIZ,
        ANALYTICS_DASHBOARD,
        HISTORY_REVIEW
    }

    private DatabaseManager databaseManager;
    private CreateQuizView createQuizView;
    private AnalyticsDashboardView analyticsDashboardView;
    private QuizHistoryView quizHistoryView;

    private CreateQuizView.GeneratedQuizData currentQuizData;
    private QuizPlayerView activeQuizPlayerView;
    private QuizResult latestQuizResult;

    private StackPane contentContainer;
    private Button navGenerateBtn;
    private Button navActiveQuizBtn;
    private Button navAnalyticsBtn;
    private Button navHistoryBtn;
    private Label sidebarDbStatsLabel;

    @Override
    public void start(Stage primaryStage) {
        this.databaseManager = new DatabaseManager();
        this.createQuizView = new CreateQuizView(this::handleQuizGenerated);
        this.analyticsDashboardView = new AnalyticsDashboardView(databaseManager);
        this.quizHistoryView = new QuizHistoryView(
                databaseManager,
                this::handleReviewHistoricalQuiz,
                this::handleHistoryMutated
        );

        BorderPane rootLayout = new BorderPane();
        rootLayout.setLeft(buildSidebar());

        this.contentContainer = new StackPane();
        rootLayout.setCenter(contentContainer);

        Scene scene = new Scene(rootLayout, 1280, 820);
        URL cssUrl = getClass().getResource("/styles/app.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }

        primaryStage.setTitle("QuizGen AI — Automated Quiz Generation & Analytics Platform");
        primaryStage.setMinWidth(1040);
        primaryStage.setMinHeight(700);
        primaryStage.setScene(scene);
        primaryStage.show();

        refreshSidebarStats();
        navigateTo(NavSection.GENERATE_QUIZ);
    }

    @Override
    public void stop() {
        stopActiveQuizTimer();
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox(8);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(256);
        sidebar.setMinWidth(240);

        // Brand Header
        VBox brandBox = new VBox(5);
        brandBox.getStyleClass().add("brand-box");

        Label badge = new Label("PURE JAVAFX");
        badge.getStyleClass().add("brand-badge");

        Label brandTitle = new Label("QuizGen AI");
        brandTitle.getStyleClass().add("brand-title");

        Label brandSubtitle = new Label("Notes-to-Quiz & Analytics");
        brandSubtitle.getStyleClass().add("brand-subtitle");

        brandBox.getChildren().addAll(badge, brandTitle, brandSubtitle);

        Label workspaceLabel = new Label("WORKSPACE");
        workspaceLabel.getStyleClass().add("nav-section-label");

        navGenerateBtn = createNavButton("✦  Generate Quiz", NavSection.GENERATE_QUIZ);
        navActiveQuizBtn = createNavButton("▶  Active Quiz", NavSection.ACTIVE_QUIZ);

        Label insightsLabel = new Label("INSIGHTS");
        insightsLabel.getStyleClass().add("nav-section-label");

        navAnalyticsBtn = createNavButton("📊  Analytics Dashboard", NavSection.ANALYTICS_DASHBOARD);
        navHistoryBtn = createNavButton("🕘  Quiz History & Review", NavSection.HISTORY_REVIEW);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        // Sidebar Footer Card showing embedded SQLite status
        VBox footerCard = new VBox(4);
        footerCard.getStyleClass().add("sidebar-footer-card");

        Label dbTitle = new Label("SQLite Analytics Store");
        dbTitle.getStyleClass().add("sidebar-footer-title");

        sidebarDbStatsLabel = new Label("Connected • 0 quizzes saved");
        sidebarDbStatsLabel.getStyleClass().add("sidebar-footer-meta");
        sidebarDbStatsLabel.setWrapText(true);

        footerCard.getChildren().addAll(dbTitle, sidebarDbStatsLabel);

        sidebar.getChildren().addAll(
                brandBox,
                workspaceLabel,
                navGenerateBtn,
                navActiveQuizBtn,
                insightsLabel,
                navAnalyticsBtn,
                navHistoryBtn,
                spacer,
                footerCard
        );
        return sidebar;
    }

    private Button createNavButton(String text, NavSection section) {
        Button button = new Button(text);
        button.getStyleClass().add("nav-button");
        button.setOnAction(e -> navigateTo(section));
        return button;
    }

    private void handleQuizGenerated(CreateQuizView.GeneratedQuizData quizData) {
        this.currentQuizData = quizData;
        this.latestQuizResult = null;
        launchQuizPlayer(quizData);
    }

    private void launchQuizPlayer(CreateQuizView.GeneratedQuizData quizData) {
        if (quizData == null || quizData.questions().isEmpty()) {
            navigateTo(NavSection.GENERATE_QUIZ);
            return;
        }
        stopActiveQuizTimer();
        this.latestQuizResult = null;
        this.activeQuizPlayerView = new QuizPlayerView(
                quizData.quizTitle(),
                quizData.config(),
                quizData.questions(),
                this::handleQuizSubmitted
        );
        navigateTo(NavSection.ACTIVE_QUIZ);
    }

    private void handleQuizSubmitted(QuizResult result) {
        this.activeQuizPlayerView = null;
        this.latestQuizResult = result;

        QuizResultReviewView reviewView = new QuizResultReviewView(
                result,
                databaseManager,
                true,
                () -> launchQuizPlayer(currentQuizData),
                () -> navigateTo(NavSection.ANALYTICS_DASHBOARD)
        );
        refreshSidebarStats();
        updateActiveNavButton(NavSection.ACTIVE_QUIZ);
        switchViewWithFade(reviewView);
    }

    private void handleReviewHistoricalQuiz(QuizResult historicalResult) {
        if (historicalResult == null) {
            return;
        }
        String difficulty = historicalResult.getQuestions().isEmpty()
                ? QuizConfig.DEFAULT_DIFFICULTY
                : historicalResult.getQuestions().get(0).getDifficulty();

        CreateQuizView.GeneratedQuizData retakeData = new CreateQuizView.GeneratedQuizData(
                historicalResult.getQuizTitle(),
                new QuizConfig(
                        historicalResult.getGenerationMode(),
                        Math.max(1, historicalResult.getTotalQuestions()),
                        difficulty,
                        0,
                        ""
                ),
                historicalResult.getQuestions()
        );

        QuizResultReviewView reviewView = new QuizResultReviewView(
                historicalResult,
                databaseManager,
                false,
                () -> {
                    this.currentQuizData = retakeData;
                    launchQuizPlayer(retakeData);
                },
                () -> navigateTo(NavSection.ANALYTICS_DASHBOARD)
        );
        updateActiveNavButton(NavSection.HISTORY_REVIEW);
        switchViewWithFade(reviewView);
    }

    private void handleHistoryMutated() {
        refreshSidebarStats();
        analyticsDashboardView.refreshAnalytics();
    }

    private void navigateTo(NavSection section) {
        updateActiveNavButton(section);

        Node targetView = switch (section) {
            case GENERATE_QUIZ -> createQuizView;
            case ACTIVE_QUIZ -> resolveActiveQuizNode();
            case ANALYTICS_DASHBOARD -> {
                analyticsDashboardView.refreshAnalytics();
                yield analyticsDashboardView;
            }
            case HISTORY_REVIEW -> {
                quizHistoryView.refreshHistory();
                yield quizHistoryView;
            }
        };

        switchViewWithFade(targetView);
    }

    private Node resolveActiveQuizNode() {
        if (activeQuizPlayerView != null) {
            return activeQuizPlayerView;
        }
        if (latestQuizResult != null) {
            return new QuizResultReviewView(
                    latestQuizResult,
                    databaseManager,
                    false,
                    () -> launchQuizPlayer(currentQuizData),
                    () -> navigateTo(NavSection.ANALYTICS_DASHBOARD)
            );
        }
        return buildEmptyActiveQuizView();
    }

    private Node buildEmptyActiveQuizView() {
        VBox page = new VBox(20);
        page.getStyleClass().add("page-container");

        Label title = new Label("Active Quiz");
        title.getStyleClass().add("page-title");

        VBox emptyCard = new VBox(12);
        emptyCard.getStyleClass().add("card");
        emptyCard.setAlignment(Pos.CENTER_LEFT);

        Label heading = new Label("No Active Quiz Loaded");
        heading.getStyleClass().add("section-title");
        Label info = new Label("Generate a quiz from your study notes first, then it will open here ready to play.");
        info.getStyleClass().add("page-subtitle");
        info.setWrapText(true);

        Button goCreateBtn = new Button("Go to Generate Quiz");
        goCreateBtn.getStyleClass().add("primary-btn");
        goCreateBtn.setOnAction(e -> navigateTo(NavSection.GENERATE_QUIZ));

        emptyCard.getChildren().addAll(heading, info, goCreateBtn);
        page.getChildren().addAll(title, emptyCard);

        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    private void switchViewWithFade(Node nextView) {
        nextView.setOpacity(0.0);
        contentContainer.getChildren().setAll(nextView);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(220), nextView);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.play();
    }

    private void updateActiveNavButton(NavSection activeSection) {
        List<Button> allNav = List.of(navGenerateBtn, navActiveQuizBtn, navAnalyticsBtn, navHistoryBtn);
        for (Button btn : allNav) {
            btn.getStyleClass().remove("nav-button-active");
        }
        Button activeBtn = switch (activeSection) {
            case GENERATE_QUIZ -> navGenerateBtn;
            case ACTIVE_QUIZ -> navActiveQuizBtn;
            case ANALYTICS_DASHBOARD -> navAnalyticsBtn;
            case HISTORY_REVIEW -> navHistoryBtn;
        };
        if (!activeBtn.getStyleClass().contains("nav-button-active")) {
            activeBtn.getStyleClass().add("nav-button-active");
        }
    }

    private void stopActiveQuizTimer() {
        if (activeQuizPlayerView != null) {
            activeQuizPlayerView.stopTimer();
            activeQuizPlayerView = null;
        }
    }

    private void refreshSidebarStats() {
        int count = databaseManager.getTotalQuizzes();
        sidebarDbStatsLabel.setText("Connected • " + count + (count == 1 ? " quiz saved" : " quizzes saved"));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
