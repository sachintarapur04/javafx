package com.quizgen.ui;

import com.quizgen.database.DatabaseManager;
import com.quizgen.model.QuizConfig;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Analytics &amp; Insights Dashboard powered by pure JavaFX Charts
 * ({@link LineChart}, {@link PieChart}, {@link BarChart}) and {@link DatabaseManager}.
 */
public class AnalyticsDashboardView extends ScrollPane {

    private static final DateTimeFormatter SHORT_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("MM/dd HH:mm");

    private final DatabaseManager databaseManager;

    private final Label kpiTotalQuizzesValue;
    private final Label kpiTotalQuizzesSub;
    private final Label kpiAverageScoreValue;
    private final Label kpiAverageScoreSub;
    private final Label kpiQuestionsValue;
    private final Label kpiQuestionsSub;
    private final Label kpiBestScoreValue;
    private final Label kpiAvgTimeSub;

    private final Label emptyBanner;

    private final LineChart<String, Number> progressionLineChart;
    private final PieChart answerBreakdownPieChart;
    private final BarChart<String, Number> modeComparisonBarChart;

    public AnalyticsDashboardView(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;

        this.kpiTotalQuizzesValue = new Label("0");
        this.kpiTotalQuizzesSub = new Label("0 Online • 0 Offline");
        this.kpiAverageScoreValue = new Label("0.0%");
        this.kpiAverageScoreSub = new Label("Across all attempts");
        this.kpiQuestionsValue = new Label("0");
        this.kpiQuestionsSub = new Label("0 correct answers");
        this.kpiBestScoreValue = new Label("0.0%");
        this.kpiAvgTimeSub = new Label("Avg time: 00:00 / quiz");

        this.emptyBanner = new Label(
                "No completed quizzes recorded yet. Generate and complete a quiz to see live performance charts."
        );

        this.progressionLineChart = createProgressionLineChart();
        this.answerBreakdownPieChart = createAnswerBreakdownPieChart();
        this.modeComparisonBarChart = createModeComparisonBarChart();

        buildLayout();
        refreshAnalytics();
    }

    private void buildLayout() {
        setFitToWidth(true);
        getStyleClass().add("page-scroll");

        VBox page = new VBox(22);
        page.getStyleClass().add("page-container");

        // Header Row
        HBox headerRow = new HBox(12);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(4);
        Label title = new Label("Analytics Dashboard");
        title.getStyleClass().add("page-title");
        Label subtitle = new Label("Track score progression, answer accuracy, and Online AI vs. Offline NLP performance.");
        subtitle.getStyleClass().add("page-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button refreshBtn = new Button("↻  Refresh Analytics");
        refreshBtn.getStyleClass().add("secondary-btn");
        refreshBtn.setOnAction(e -> refreshAnalytics());

        headerRow.getChildren().addAll(titleBox, spacer, refreshBtn);

        // Empty State Info Banner
        emptyBanner.getStyleClass().add("card-subtle");
        emptyBanner.setMaxWidth(Double.MAX_VALUE);
        emptyBanner.setWrapText(true);
        emptyBanner.setStyle("-fx-text-fill: #475569; -fx-font-weight: 600;");

        // Top 4 KPI Summary Cards
        HBox kpiRow = new HBox(16);
        kpiRow.getChildren().addAll(
                buildKpiCard("TOTAL QUIZZES TAKEN", kpiTotalQuizzesValue, kpiTotalQuizzesSub, "#4F46E5"),
                buildKpiCard("OVERALL AVERAGE SCORE", kpiAverageScoreValue, kpiAverageScoreSub, "#10B981"),
                buildKpiCard("QUESTIONS PRACTICED", kpiQuestionsValue, kpiQuestionsSub, "#0EA5E9"),
                buildKpiCard("BEST SCORE & AVG TIME", kpiBestScoreValue, kpiAvgTimeSub, "#F59E0B")
        );

        // Chart 1: Full-width LineChart Card
        VBox lineChartCard = new VBox(8);
        lineChartCard.getStyleClass().add("card");
        lineChartCard.getChildren().add(progressionLineChart);

        // Bottom Row: PieChart + BarChart Side-by-Side
        HBox bottomChartsRow = new HBox(18);

        VBox pieCard = new VBox(8);
        pieCard.getStyleClass().add("card");
        HBox.setHgrow(pieCard, Priority.ALWAYS);
        pieCard.getChildren().add(answerBreakdownPieChart);

        VBox barCard = new VBox(8);
        barCard.getStyleClass().add("card");
        HBox.setHgrow(barCard, Priority.ALWAYS);
        barCard.getChildren().add(modeComparisonBarChart);

        bottomChartsRow.getChildren().addAll(pieCard, barCard);

        page.getChildren().addAll(headerRow, emptyBanner, kpiRow, lineChartCard, bottomChartsRow);
        setContent(page);
    }

    private VBox buildKpiCard(String titleText, Label valueLabel, Label subLabel, String accentHex) {
        VBox card = new VBox(6);
        card.getStyleClass().add("kpi-card");
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMinWidth(180);

        Region accentBar = new Region();
        accentBar.setPrefHeight(4);
        accentBar.setMaxWidth(42);
        accentBar.setStyle("-fx-background-color: " + accentHex + "; -fx-background-radius: 999;");

        Label title = new Label(titleText);
        title.getStyleClass().add("kpi-card-title");
        title.setPadding(new Insets(4, 0, 0, 0));

        valueLabel.getStyleClass().add("kpi-card-value");
        subLabel.getStyleClass().add("kpi-card-sub");
        subLabel.setWrapText(true);

        card.getChildren().addAll(accentBar, title, valueLabel, subLabel);
        return card;
    }

    private LineChart<String, Number> createProgressionLineChart() {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Quiz Attempts (Chronological)");

        NumberAxis yAxis = new NumberAxis(0, 100, 20);
        yAxis.setLabel("Score (%)");
        yAxis.setAutoRanging(false);

        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle("Score Progression Over Time");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(300);
        chart.setMinHeight(270);
        return chart;
    }

    private PieChart createAnswerBreakdownPieChart() {
        PieChart chart = new PieChart();
        chart.setTitle("Overall Answer Breakdown");
        chart.setLabelsVisible(true);
        chart.setAnimated(false);
        chart.setPrefHeight(310);
        chart.setMinHeight(280);
        return chart;
    }

    private BarChart<String, Number> createModeComparisonBarChart() {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Generation Mode");

        NumberAxis yAxis = new NumberAxis(0, 100, 20);
        yAxis.setLabel("Accuracy (%)");
        yAxis.setAutoRanging(false);

        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setTitle("Performance Comparison: Online AI vs. Offline NLP");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setCategoryGap(48);
        chart.setBarGap(8);
        chart.setPrefHeight(310);
        chart.setMinHeight(280);
        return chart;
    }

    /**
     * Reloads all KPI metrics and JavaFX charts directly from {@link DatabaseManager}.
     */
    public final void refreshAnalytics() {
        DatabaseManager.AnalyticsSummary summary = databaseManager.getAnalyticsSummary();

        boolean hasData = summary.totalQuizzes() > 0;
        emptyBanner.setVisible(!hasData);
        emptyBanner.setManaged(!hasData);

        updateKpiCards(summary);
        updateLineChart(summary.performanceTrend());
        updatePieChart(summary.answerBreakdown());
        updateBarChart(summary.accuracyByMode(), summary.quizCountByMode());
    }

    private void updateKpiCards(DatabaseManager.AnalyticsSummary summary) {
        int onlineCount = summary.quizCountByMode().getOrDefault(QuizConfig.GenerationMode.ONLINE_AI, 0);
        int offlineCount = summary.quizCountByMode().getOrDefault(QuizConfig.GenerationMode.OFFLINE_NLP, 0);

        kpiTotalQuizzesValue.setText(String.valueOf(summary.totalQuizzes()));
        kpiTotalQuizzesSub.setText(onlineCount + " Online AI  •  " + offlineCount + " Offline NLP");

        kpiAverageScoreValue.setText(String.format("%.1f%%", summary.averageScore()));
        kpiAverageScoreSub.setText(summary.totalQuizzes() == 0
                ? "No attempts yet"
                : "Across " + summary.totalQuizzes() + (summary.totalQuizzes() == 1 ? " quiz" : " quizzes"));

        DatabaseManager.AnswerBreakdown breakdown = summary.answerBreakdown();
        kpiQuestionsValue.setText(String.valueOf(summary.totalQuestionsAttempted()));
        kpiQuestionsSub.setText(breakdown.totalCorrect() + " correct  •  " + breakdown.totalWrong() + " wrong");

        kpiBestScoreValue.setText(String.format("%.1f%%", summary.bestScore()));
        int avgSeconds = summary.totalQuizzes() > 0
                ? summary.totalTimeTakenSeconds() / summary.totalQuizzes()
                : 0;
        kpiAvgTimeSub.setText("Avg time: " + formatSeconds(avgSeconds) + " / quiz");
    }

    private void updateLineChart(List<DatabaseManager.PerformanceTrendPoint> trendPoints) {
        progressionLineChart.getData().clear();
        if (trendPoints.isEmpty()) {
            return;
        }

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Quiz Score (%)");

        for (int i = 0; i < trendPoints.size(); i++) {
            DatabaseManager.PerformanceTrendPoint pt = trendPoints.get(i);
            String shortTitle = pt.quizTitle().length() > 14
                    ? pt.quizTitle().substring(0, 14) + "…"
                    : pt.quizTitle();
            String xLabel = "#" + (i + 1) + " " + shortTitle;

            XYChart.Data<String, Number> dataPoint = new XYChart.Data<>(xLabel, pt.scorePercentage());
            series.getData().add(dataPoint);

            Node node = dataPoint.getNode();
            if (node != null) {
                installTrendTooltip(node, pt);
            } else {
                dataPoint.nodeProperty().addListener((obs, oldNode, newNode) -> {
                    if (newNode != null) {
                        installTrendTooltip(newNode, pt);
                    }
                });
            }
        }

        progressionLineChart.getData().add(series);
    }

    private void installTrendTooltip(Node node, DatabaseManager.PerformanceTrendPoint pt) {
        String dateText = pt.timestamp() != null ? pt.timestamp().format(SHORT_DATE_FORMATTER) : "";
        Tooltip tip = new Tooltip(String.format(
                "%s%nScore: %.1f%% (%d/%d)%nMode: %s%nDate: %s",
                pt.quizTitle(),
                pt.scorePercentage(),
                pt.correctAnswers(),
                pt.totalQuestions(),
                pt.generationMode().getDisplayName(),
                dateText
        ));
        Tooltip.install(node, tip);
    }

    private void updatePieChart(DatabaseManager.AnswerBreakdown breakdown) {
        int correct = breakdown.totalCorrect();
        int wrong = breakdown.totalWrong();
        int skipped = breakdown.totalSkipped();
        int total = correct + wrong + skipped;

        ObservableList<PieChart.Data> slices = FXCollections.observableArrayList();
        if (total == 0) {
            PieChart.Data emptySlice = new PieChart.Data("No Data Yet (0)", 1);
            slices.add(emptySlice);
            answerBreakdownPieChart.setData(slices);
            if (emptySlice.getNode() != null) {
                emptySlice.getNode().setStyle("-fx-pie-color: #CBD5E1;");
            }
            return;
        }

        PieChart.Data correctSlice = new PieChart.Data("Correct (" + correct + ")", correct);
        PieChart.Data wrongSlice = new PieChart.Data("Incorrect (" + wrong + ")", wrong);
        PieChart.Data skippedSlice = new PieChart.Data("Skipped (" + skipped + ")", skipped);
        slices.add(correctSlice);
        slices.add(wrongSlice);
        slices.add(skippedSlice);

        answerBreakdownPieChart.setData(slices);

        applyPieSliceStyling(correctSlice, "#10B981", total);
        applyPieSliceStyling(wrongSlice, "#EF4444", total);
        applyPieSliceStyling(skippedSlice, "#94A3B8", total);
    }

    private void applyPieSliceStyling(PieChart.Data slice, String colorHex, int total) {
        double pct = total > 0 ? (slice.getPieValue() * 100.0) / total : 0.0;
        Runnable apply = () -> {
            Node n = slice.getNode();
            if (n != null) {
                n.setStyle("-fx-pie-color: " + colorHex + ";");
                Tooltip.install(n, new Tooltip(String.format("%s — %.1f%%", slice.getName(), pct)));
            }
        };
        if (slice.getNode() != null) {
            apply.run();
        } else {
            slice.nodeProperty().addListener((obs, o, n) -> apply.run());
        }
    }

    private void updateBarChart(Map<QuizConfig.GenerationMode, Double> accuracyByMode,
                                Map<QuizConfig.GenerationMode, Integer> countByMode) {
        modeComparisonBarChart.getData().clear();

        double onlineAcc = accuracyByMode.getOrDefault(QuizConfig.GenerationMode.ONLINE_AI, 0.0);
        double offlineAcc = accuracyByMode.getOrDefault(QuizConfig.GenerationMode.OFFLINE_NLP, 0.0);
        int onlineCount = countByMode.getOrDefault(QuizConfig.GenerationMode.ONLINE_AI, 0);
        int offlineCount = countByMode.getOrDefault(QuizConfig.GenerationMode.OFFLINE_NLP, 0);

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Accuracy (%)");

        XYChart.Data<String, Number> onlineBar = new XYChart.Data<>("Online AI Mode", onlineAcc);
        XYChart.Data<String, Number> offlineBar = new XYChart.Data<>("Offline NLP Mode", offlineAcc);
        series.getData().add(onlineBar);
        series.getData().add(offlineBar);

        modeComparisonBarChart.getData().add(series);

        applyBarStyling(onlineBar, "#4F46E5", "Online AI Mode", onlineAcc, onlineCount);
        applyBarStyling(offlineBar, "#10B981", "Offline NLP Mode", offlineAcc, offlineCount);
    }

    private void applyBarStyling(XYChart.Data<String, Number> barData,
                                 String colorHex,
                                 String modeLabel,
                                 double accuracy,
                                 int quizCount) {
        Runnable apply = () -> {
            Node node = barData.getNode();
            if (node != null) {
                node.setStyle("-fx-bar-fill: " + colorHex + ";");
                Tooltip.install(node, new Tooltip(String.format(
                        "%s%nAccuracy: %.1f%%%nQuizzes: %d",
                        modeLabel, accuracy, quizCount
                )));
            }
        };
        if (barData.getNode() != null) {
            apply.run();
        } else {
            barData.nodeProperty().addListener((obs, o, n) -> apply.run());
        }
    }

    private static String formatSeconds(int totalSeconds) {
        int mins = Math.max(0, totalSeconds) / 60;
        int secs = Math.max(0, totalSeconds) % 60;
        return String.format("%02d:%02d", mins, secs);
    }
}
