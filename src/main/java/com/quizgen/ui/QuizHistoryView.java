package com.quizgen.ui;

import com.quizgen.database.DatabaseManager;
import com.quizgen.model.QuizConfig;
import com.quizgen.model.QuizResult;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Past Quiz History &amp; Review view backed by {@link DatabaseManager} and a searchable,
 * sortable JavaFX {@link TableView}.
 */
public class QuizHistoryView extends VBox {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final DatabaseManager databaseManager;
    private final Consumer<QuizResult> onReviewQuiz;
    private final Runnable onHistoryChanged;

    private final ObservableList<QuizResult> masterList;
    private final FilteredList<QuizResult> filteredList;
    private final TableView<QuizResult> historyTable;
    private final TextField searchField;
    private final Label summaryCountLabel;

    private final Button reviewSelectedBtn;
    private final Button deleteSelectedBtn;
    private final Button clearAllBtn;

    public QuizHistoryView(DatabaseManager databaseManager,
                           Consumer<QuizResult> onReviewQuiz,
                           Runnable onHistoryChanged) {
        this.databaseManager = databaseManager;
        this.onReviewQuiz = onReviewQuiz;
        this.onHistoryChanged = onHistoryChanged;

        this.masterList = FXCollections.observableArrayList();
        this.filteredList = new FilteredList<>(masterList, r -> true);
        this.historyTable = new TableView<>();
        this.searchField = new TextField();
        this.summaryCountLabel = new Label("0 quizzes");

        this.reviewSelectedBtn = new Button("Review Selected");
        this.deleteSelectedBtn = new Button("Delete Selected");
        this.clearAllBtn = new Button("Clear All History");

        buildLayout();
        configureTable();
        wireEvents();
        refreshHistory();
    }

    private void buildLayout() {
        getStyleClass().add("page-container");
        setSpacing(18);

        // Header Row
        HBox headerRow = new HBox(12);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(4);
        Label title = new Label("Quiz History & Review");
        title.getStyleClass().add("page-title");
        Label subtitle = new Label("Inspect past quiz attempts, search by title or mode, and open full question reviews.");
        subtitle.getStyleClass().add("page-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        summaryCountLabel.getStyleClass().addAll("badge-pill", "badge-indigo");
        headerRow.getChildren().addAll(titleBox, headerSpacer, summaryCountLabel);

        // Toolbar Card (Search + Actions)
        HBox toolbarCard = new HBox(12);
        toolbarCard.getStyleClass().add("card");
        toolbarCard.setAlignment(Pos.CENTER_LEFT);

        searchField.setPromptText("Search by quiz title or mode (Online / Offline)...");
        searchField.setPrefWidth(340);
        HBox.setHgrow(searchField, Priority.ALWAYS);

        reviewSelectedBtn.getStyleClass().add("primary-btn");
        reviewSelectedBtn.setDisable(true);

        deleteSelectedBtn.getStyleClass().add("danger-btn");
        deleteSelectedBtn.setDisable(true);

        clearAllBtn.getStyleClass().add("danger-btn");

        toolbarCard.getChildren().addAll(searchField, reviewSelectedBtn, deleteSelectedBtn, clearAllBtn);

        // Table Container Card
        VBox tableCard = new VBox(10);
        tableCard.getStyleClass().add("card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);
        VBox.setVgrow(historyTable, Priority.ALWAYS);

        Label hintLabel = new Label("Tip: Double-click any row or select an attempt and click \"Review Selected\" to inspect answers and explanations.");
        hintLabel.getStyleClass().add("muted-label");

        tableCard.getChildren().addAll(historyTable, hintLabel);

        getChildren().addAll(headerRow, toolbarCard, tableCard);
    }

    @SuppressWarnings("unchecked")
    private void configureTable() {
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        Label placeholder = new Label("No matching quiz attempts found.");
        placeholder.getStyleClass().add("muted-label");
        historyTable.setPlaceholder(placeholder);

        TableColumn<QuizResult, String> dateCol = new TableColumn<>("Date");
        dateCol.setMinWidth(135);
        dateCol.setMaxWidth(175);
        dateCol.setCellValueFactory(cell -> {
            QuizResult r = cell.getValue();
            String formatted = r.getTimestamp() != null ? r.getTimestamp().format(DATE_FORMATTER) : "";
            return new SimpleStringProperty(formatted);
        });

        TableColumn<QuizResult, String> titleCol = new TableColumn<>("Quiz Title");
        titleCol.setMinWidth(200);
        titleCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getQuizTitle()));

        TableColumn<QuizResult, QuizConfig.GenerationMode> modeCol = new TableColumn<>("Mode");
        modeCol.setMinWidth(135);
        modeCol.setMaxWidth(175);
        modeCol.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue().getGenerationMode()));
        modeCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(QuizConfig.GenerationMode mode, boolean empty) {
                super.updateItem(mode, empty);
                if (empty || mode == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    boolean isOnline = mode == QuizConfig.GenerationMode.ONLINE_AI;
                    Label pill = new Label(isOnline ? "Online AI" : "Offline NLP");
                    pill.getStyleClass().addAll("badge-pill", isOnline ? "badge-indigo" : "badge-emerald");
                    setGraphic(pill);
                    setText(null);
                }
            }
        });

        TableColumn<QuizResult, Number> questionsCol = new TableColumn<>("Questions");
        questionsCol.setMinWidth(90);
        questionsCol.setMaxWidth(120);
        questionsCol.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().getTotalQuestions()));

        TableColumn<QuizResult, Number> scoreCol = new TableColumn<>("Score %");
        scoreCol.setMinWidth(95);
        scoreCol.setMaxWidth(130);
        scoreCol.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue().getScorePercentage()));
        scoreCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number score, boolean empty) {
                super.updateItem(score, empty);
                if (empty || score == null) {
                    setText(null);
                    setStyle("");
                } else {
                    double pct = score.doubleValue();
                    setText(String.format("%.1f%%", pct));
                    if (pct >= 75.0) {
                        setStyle("-fx-font-weight: bold; -fx-text-fill: #047857;");
                    } else if (pct >= 50.0) {
                        setStyle("-fx-font-weight: bold; -fx-text-fill: #B45309;");
                    } else {
                        setStyle("-fx-font-weight: bold; -fx-text-fill: #DC2626;");
                    }
                }
            }
        });

        TableColumn<QuizResult, String> timeCol = new TableColumn<>("Time Taken");
        timeCol.setMinWidth(95);
        timeCol.setMaxWidth(130);
        timeCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getFormattedTimeTaken()));

        historyTable.getColumns().addAll(dateCol, titleCol, modeCol, questionsCol, scoreCol, timeCol);

        SortedList<QuizResult> sortedList = new SortedList<>(filteredList);
        sortedList.comparatorProperty().bind(historyTable.comparatorProperty());
        historyTable.setItems(sortedList);
    }

    private void wireEvents() {
        searchField.textProperty().addListener((obs, oldVal, newVal) -> applyFilter(newVal));

        historyTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, newSel) -> {
            boolean hasSelection = (newSel != null);
            reviewSelectedBtn.setDisable(!hasSelection);
            deleteSelectedBtn.setDisable(!hasSelection);
        });

        historyTable.setRowFactory(tv -> {
            TableRow<QuizResult> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty() && onReviewQuiz != null) {
                    onReviewQuiz.accept(row.getItem());
                }
            });
            return row;
        });

        reviewSelectedBtn.setOnAction(e -> {
            QuizResult selected = historyTable.getSelectionModel().getSelectedItem();
            if (selected != null && onReviewQuiz != null) {
                onReviewQuiz.accept(selected);
            }
        });

        deleteSelectedBtn.setOnAction(e -> handleDeleteSelected());
        clearAllBtn.setOnAction(e -> handleClearAll());
    }

    private void applyFilter(String query) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        filteredList.setPredicate(result -> {
            if (normalized.isEmpty()) {
                return true;
            }
            String titleMatch = result.getQuizTitle().toLowerCase(Locale.ROOT);
            String modeNameMatch = result.getGenerationMode().name().toLowerCase(Locale.ROOT);
            String modeDisplayMatch = result.getGenerationMode().getDisplayName().toLowerCase(Locale.ROOT);
            return titleMatch.contains(normalized)
                    || modeNameMatch.contains(normalized)
                    || modeDisplayMatch.contains(normalized);
        });
        updateCountBadge();
    }

    private void handleDeleteSelected() {
        QuizResult selected = historyTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Delete Quiz Attempt");
        confirm.setHeaderText("Delete \"" + selected.getQuizTitle() + "\"?");
        confirm.setContentText("This will permanently remove this quiz attempt and its questions from SQLite history.");
        if (getScene() != null && getScene().getWindow() != null) {
            confirm.initOwner(getScene().getWindow());
        }

        ButtonType deleteBtn = new ButtonType("Delete", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelBtn = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(deleteBtn, cancelBtn);

        Optional<ButtonType> choice = confirm.showAndWait();
        if (choice.isPresent() && choice.get() == deleteBtn) {
            databaseManager.deleteQuizResult(selected.getId());
            refreshHistory();
            if (onHistoryChanged != null) {
                onHistoryChanged.run();
            }
        }
    }

    private void handleClearAll() {
        if (masterList.isEmpty()) {
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Clear All Quiz History");
        confirm.setHeaderText("Delete all " + masterList.size() + " saved quiz attempts?");
        confirm.setContentText("This action cannot be undone and will reset all Analytics Dashboard charts.");
        if (getScene() != null && getScene().getWindow() != null) {
            confirm.initOwner(getScene().getWindow());
        }

        ButtonType clearBtn = new ButtonType("Clear All", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelBtn = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(clearBtn, cancelBtn);

        Optional<ButtonType> choice = confirm.showAndWait();
        if (choice.isPresent() && choice.get() == clearBtn) {
            databaseManager.clearAllHistory();
            refreshHistory();
            if (onHistoryChanged != null) {
                onHistoryChanged.run();
            }
        }
    }

    /**
     * Reloads all saved {@link QuizResult} records from {@link DatabaseManager}.
     */
    public final void refreshHistory() {
        List<QuizResult> records = databaseManager.getAllQuizResults();
        masterList.setAll(records);
        applyFilter(searchField.getText());
        clearAllBtn.setDisable(masterList.isEmpty());
    }

    private void updateCountBadge() {
        int shown = filteredList.size();
        int total = masterList.size();
        if (shown == total) {
            summaryCountLabel.setText(total + (total == 1 ? " attempt" : " attempts"));
        } else {
            summaryCountLabel.setText(shown + " of " + total + " shown");
        }
    }
}
