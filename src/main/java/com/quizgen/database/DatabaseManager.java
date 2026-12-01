package com.quizgen.database;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import com.quizgen.model.QuizResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Type;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pure Java JDBC &amp; SQLite persistence and analytics manager backed by {@code quiz_analytics.db}.
 * Automatically initializes schema tables and provides CRUD operations plus aggregate statistics
 * for JavaFX dashboard charts.
 */
public class DatabaseManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseManager.class);
    private static final String DEFAULT_DB_PATH = "quiz_analytics.db";
    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final Type STRING_LIST_TYPE = new TypeToken<List<String>>() {}.getType();

    private final String jdbcUrl;
    private final Gson gson;

    /**
     * Immutable data point representing a single quiz attempt in chronological performance trends.
     */
    public record PerformanceTrendPoint(
            long quizId,
            String quizTitle,
            LocalDateTime timestamp,
            double scorePercentage,
            QuizConfig.GenerationMode generationMode,
            int correctAnswers,
            int totalQuestions
    ) {}

    /**
     * Aggregate totals of correct, wrong, and skipped answers across all quizzes.
     */
    public record AnswerBreakdown(
            int totalCorrect,
            int totalWrong,
            int totalSkipped
    ) {}

    /**
     * Comprehensive snapshot of analytics metrics for the JavaFX Dashboard.
     */
    public record AnalyticsSummary(
            int totalQuizzes,
            double averageScore,
            double bestScore,
            int totalQuestionsAttempted,
            int totalTimeTakenSeconds,
            AnswerBreakdown answerBreakdown,
            Map<QuizConfig.GenerationMode, Double> accuracyByMode,
            Map<QuizConfig.GenerationMode, Integer> quizCountByMode,
            Map<String, Double> accuracyByTopic,
            Map<String, Double> accuracyByDifficulty,
            List<PerformanceTrendPoint> performanceTrend
    ) {}

    public DatabaseManager() {
        this(DEFAULT_DB_PATH);
    }

    public DatabaseManager(String dbFilePath) {
        String safePath = (dbFilePath == null || dbFilePath.isBlank()) ? DEFAULT_DB_PATH : dbFilePath.trim();
        this.jdbcUrl = safePath.startsWith("jdbc:sqlite:") ? safePath : "jdbc:sqlite:" + safePath;
        this.gson = new Gson();
        initializeDatabase();
    }

    /**
     * Opens a new SQLite JDBC connection with foreign keys enabled.
     */
    private Connection openConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
        }
        return connection;
    }

    /**
     * Automatically creates the {@code quiz_results} and {@code quiz_questions} tables and indexes if absent.
     */
    public final void initializeDatabase() {
        String createResultsTable = """
                CREATE TABLE IF NOT EXISTS quiz_results (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    quiz_title TEXT NOT NULL,
                    generation_mode TEXT NOT NULL,
                    total_questions INTEGER NOT NULL,
                    correct_answers INTEGER NOT NULL,
                    wrong_answers INTEGER NOT NULL,
                    skipped_answers INTEGER NOT NULL,
                    score_percentage REAL NOT NULL,
                    time_taken_seconds INTEGER NOT NULL,
                    timestamp TEXT NOT NULL
                );
                """;

        String createQuestionsTable = """
                CREATE TABLE IF NOT EXISTS quiz_questions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    quiz_result_id INTEGER NOT NULL,
                    question_index INTEGER NOT NULL,
                    question_text TEXT NOT NULL,
                    options_json TEXT NOT NULL,
                    correct_option_index INTEGER NOT NULL,
                    explanation TEXT,
                    difficulty TEXT,
                    topic_tag TEXT,
                    user_selected_index INTEGER NOT NULL DEFAULT -1,
                    FOREIGN KEY (quiz_result_id) REFERENCES quiz_results(id) ON DELETE CASCADE
                );
                """;

        String createTimestampIdx = """
                CREATE INDEX IF NOT EXISTS idx_quiz_results_timestamp
                ON quiz_results(timestamp);
                """;

        String createQuestionFkIdx = """
                CREATE INDEX IF NOT EXISTS idx_quiz_questions_result_id
                ON quiz_questions(quiz_result_id);
                """;

        try (Connection conn = openConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(createResultsTable);
            stmt.execute(createQuestionsTable);
            stmt.execute(createTimestampIdx);
            stmt.execute(createQuestionFkIdx);
            LOGGER.info("SQLite database initialized at {}", jdbcUrl);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize SQLite database schema at " + jdbcUrl, e);
        }
    }

    /**
     * Saves a completed {@link QuizResult} and all its {@link Question} items in a single transaction.
     *
     * @param result the quiz result to persist
     * @return the newly generated database row ID
     */
    public synchronized long saveQuizResult(QuizResult result) {
        if (result == null) {
            throw new IllegalArgumentException("QuizResult must not be null.");
        }

        String insertResultSql = """
                INSERT INTO quiz_results (
                    quiz_title, generation_mode, total_questions, correct_answers,
                    wrong_answers, skipped_answers, score_percentage, time_taken_seconds, timestamp
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?);
                """;

        String insertQuestionSql = """
                INSERT INTO quiz_questions (
                    quiz_result_id, question_index, question_text, options_json,
                    correct_option_index, explanation, difficulty, topic_tag, user_selected_index
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?);
                """;

        LocalDateTime ts = result.getTimestamp() != null ? result.getTimestamp() : LocalDateTime.now();
        result.setTimestamp(ts);

        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try {
                long generatedId;
                try (PreparedStatement psResult = conn.prepareStatement(insertResultSql)) {
                    psResult.setString(1, result.getQuizTitle());
                    psResult.setString(2, result.getGenerationMode().name());
                    psResult.setInt(3, result.getTotalQuestions());
                    psResult.setInt(4, result.getCorrectAnswers());
                    psResult.setInt(5, result.getWrongAnswers());
                    psResult.setInt(6, result.getSkippedAnswers());
                    psResult.setDouble(7, result.getScorePercentage());
                    psResult.setInt(8, result.getTimeTakenSeconds());
                    psResult.setString(9, ts.format(ISO_FORMATTER));
                    psResult.executeUpdate();
                }

                try (Statement idStmt = conn.createStatement();
                     ResultSet keys = idStmt.executeQuery("SELECT last_insert_rowid();")) {
                    if (!keys.next()) {
                        throw new SQLException("Inserting quiz_results failed; no generated ID returned.");
                    }
                    generatedId = keys.getLong(1);
                    result.setId(generatedId);
                }

                List<Question> questions = result.getQuestions();
                if (!questions.isEmpty()) {
                    try (PreparedStatement psQuestion = conn.prepareStatement(insertQuestionSql)) {
                        for (int i = 0; i < questions.size(); i++) {
                            Question q = questions.get(i);
                            psQuestion.setLong(1, generatedId);
                            psQuestion.setInt(2, i);
                            psQuestion.setString(3, q.getQuestionText());
                            psQuestion.setString(4, gson.toJson(q.getOptions()));
                            psQuestion.setInt(5, q.getCorrectOptionIndex());
                            psQuestion.setString(6, q.getExplanation());
                            psQuestion.setString(7, q.getDifficulty());
                            psQuestion.setString(8, q.getTopicTag());
                            psQuestion.setInt(9, q.getUserSelectedIndex());
                            psQuestion.addBatch();
                        }
                        psQuestion.executeBatch();
                    }
                }

                conn.commit();
                LOGGER.debug("Saved QuizResult id={} title='{}'", generatedId, result.getQuizTitle());
                return generatedId;
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save QuizResult to SQLite database.", e);
        }
    }

    /**
     * Fetches a single {@link QuizResult} by its primary key ID, including all associated questions.
     */
    public Optional<QuizResult> getQuizResultById(long id) {
        String sql = """
                SELECT id, quiz_title, generation_mode, total_questions, correct_answers,
                       wrong_answers, skipped_answers, score_percentage, time_taken_seconds, timestamp
                FROM quiz_results
                WHERE id = ?;
                """;

        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                List<Question> questions = fetchQuestionsForQuizIds(conn, List.of(id))
                        .getOrDefault(id, Collections.emptyList());
                return Optional.of(mapQuizResult(rs, questions));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to fetch QuizResult for id=" + id, e);
        }
    }

    /**
     * Fetches all saved {@link QuizResult} records ordered newest-first, hydrated with their questions.
     */
    public List<QuizResult> getAllQuizResults() {
        return fetchQuizResultsWithLimit(-1);
    }

    /**
     * Fetches the most recent {@code limit} {@link QuizResult} records ordered newest-first.
     */
    public List<QuizResult> getRecentQuizResults(int limit) {
        if (limit <= 0) {
            return Collections.emptyList();
        }
        return fetchQuizResultsWithLimit(limit);
    }

    private List<QuizResult> fetchQuizResultsWithLimit(int limit) {
        String baseSql = """
                SELECT id, quiz_title, generation_mode, total_questions, correct_answers,
                       wrong_answers, skipped_answers, score_percentage, time_taken_seconds, timestamp
                FROM quiz_results
                ORDER BY timestamp DESC, id DESC
                """;
        String sql = limit > 0 ? baseSql + " LIMIT ?;" : baseSql + ";";

        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            if (limit > 0) {
                ps.setInt(1, limit);
            }

            List<QuizResultHeader> headers = new ArrayList<>();
            List<Long> quizIds = new ArrayList<>();

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    quizIds.add(id);
                    headers.add(new QuizResultHeader(
                            id,
                            rs.getString("quiz_title"),
                            QuizConfig.GenerationMode.fromString(rs.getString("generation_mode")),
                            rs.getInt("total_questions"),
                            rs.getInt("correct_answers"),
                            rs.getInt("wrong_answers"),
                            rs.getInt("skipped_answers"),
                            rs.getDouble("score_percentage"),
                            rs.getInt("time_taken_seconds"),
                            parseTimestamp(rs.getString("timestamp"))
                    ));
                }
            }

            if (headers.isEmpty()) {
                return Collections.emptyList();
            }

            Map<Long, List<Question>> questionsByQuizId = fetchQuestionsForQuizIds(conn, quizIds);
            List<QuizResult> results = new ArrayList<>(headers.size());
            for (QuizResultHeader h : headers) {
                List<Question> qList = questionsByQuizId.getOrDefault(h.id(), Collections.emptyList());
                results.add(new QuizResult(
                        h.id(),
                        h.quizTitle(),
                        h.generationMode(),
                        h.totalQuestions(),
                        h.correctAnswers(),
                        h.wrongAnswers(),
                        h.skippedAnswers(),
                        h.scorePercentage(),
                        h.timeTakenSeconds(),
                        h.timestamp(),
                        qList
                ));
            }
            return results;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to fetch QuizResult history.", e);
        }
    }

    private Map<Long, List<Question>> fetchQuestionsForQuizIds(Connection conn, List<Long> quizIds) throws SQLException {
        if (quizIds.isEmpty()) {
            return Collections.emptyMap();
        }

        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < quizIds.size(); i++) {
            if (i > 0) {
                placeholders.append(", ");
            }
            placeholders.append("?");
        }

        String sql = "SELECT quiz_result_id, question_text, options_json, correct_option_index, "
                + "explanation, difficulty, topic_tag, user_selected_index "
                + "FROM quiz_questions "
                + "WHERE quiz_result_id IN (" + placeholders + ") "
                + "ORDER BY quiz_result_id ASC, question_index ASC;";

        Map<Long, List<Question>> grouped = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < quizIds.size(); i++) {
                ps.setLong(i + 1, quizIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long quizId = rs.getLong("quiz_result_id");
                    List<String> options = deserializeOptions(rs.getString("options_json"));
                    Question question = new Question(
                            rs.getString("question_text"),
                            options,
                            rs.getInt("correct_option_index"),
                            rs.getString("explanation"),
                            rs.getString("difficulty"),
                            rs.getString("topic_tag"),
                            rs.getInt("user_selected_index")
                    );
                    grouped.computeIfAbsent(quizId, k -> new ArrayList<>()).add(question);
                }
            }
        }
        return grouped;
    }

    /**
     * Deletes a single quiz result and its associated questions by ID.
     *
     * @return true if a record was deleted
     */
    public synchronized boolean deleteQuizResult(long id) {
        String sql = "DELETE FROM quiz_results WHERE id = ?;";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete QuizResult id=" + id, e);
        }
    }

    /**
     * Clears all quiz history and questions from the database.
     */
    public synchronized void clearAllHistory() {
        String sql = "DELETE FROM quiz_results;";
        try (Connection conn = openConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clear quiz history.", e);
        }
    }

    /**
     * Returns the total number of completed quizzes stored in the database.
     */
    public int getTotalQuizzes() {
        String sql = "SELECT COUNT(*) AS cnt FROM quiz_results;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt("cnt") : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query total quizzes.", e);
        }
    }

    /**
     * Returns the arithmetic mean of {@code score_percentage} across all quizzes (0.0 if none).
     */
    public double getAverageScore() {
        String sql = "SELECT COALESCE(AVG(score_percentage), 0.0) AS avg_score FROM quiz_results;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? roundTwoDecimals(rs.getDouble("avg_score")) : 0.0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query average score.", e);
        }
    }

    /**
     * Returns the highest {@code score_percentage} achieved across all quizzes (0.0 if none).
     */
    public double getBestScore() {
        String sql = "SELECT COALESCE(MAX(score_percentage), 0.0) AS best_score FROM quiz_results;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? roundTwoDecimals(rs.getDouble("best_score")) : 0.0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query best score.", e);
        }
    }

    /**
     * Returns the total number of questions across all stored quizzes.
     */
    public int getTotalQuestionsAttempted() {
        String sql = "SELECT COALESCE(SUM(total_questions), 0) AS total_q FROM quiz_results;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt("total_q") : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query total questions attempted.", e);
        }
    }

    /**
     * Returns the total cumulative quiz time in seconds across all stored quizzes.
     */
    public int getTotalTimeTakenSeconds() {
        String sql = "SELECT COALESCE(SUM(time_taken_seconds), 0) AS total_time FROM quiz_results;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt("total_time") : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query total time taken.", e);
        }
    }

    /**
     * Returns aggregate counts of correct, wrong, and skipped answers across all quizzes.
     */
    public AnswerBreakdown getAnswerBreakdown() {
        String sql = """
                SELECT COALESCE(SUM(correct_answers), 0) AS total_correct,
                       COALESCE(SUM(wrong_answers), 0) AS total_wrong,
                       COALESCE(SUM(skipped_answers), 0) AS total_skipped
                FROM quiz_results;
                """;
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
                return new AnswerBreakdown(
                        rs.getInt("total_correct"),
                        rs.getInt("total_wrong"),
                        rs.getInt("total_skipped")
                );
            }
            return new AnswerBreakdown(0, 0, 0);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query answer breakdown.", e);
        }
    }

    /**
     * Computes weighted question accuracy percentage (correct / total * 100) grouped by {@link QuizConfig.GenerationMode}.
     */
    public Map<QuizConfig.GenerationMode, Double> getAccuracyByMode() {
        Map<QuizConfig.GenerationMode, Double> result = new EnumMap<>(QuizConfig.GenerationMode.class);
        for (QuizConfig.GenerationMode mode : QuizConfig.GenerationMode.values()) {
            result.put(mode, 0.0);
        }

        String sql = """
                SELECT generation_mode,
                       COALESCE(SUM(correct_answers), 0) AS correct_sum,
                       COALESCE(SUM(total_questions), 0) AS total_sum
                FROM quiz_results
                GROUP BY generation_mode;
                """;

        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                QuizConfig.GenerationMode mode = QuizConfig.GenerationMode.fromString(rs.getString("generation_mode"));
                int correctSum = rs.getInt("correct_sum");
                int totalSum = rs.getInt("total_sum");
                double accuracy = totalSum > 0 ? roundTwoDecimals((correctSum * 100.0) / totalSum) : 0.0;
                result.put(mode, accuracy);
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query accuracy by generation mode.", e);
        }
    }

    /**
     * Returns the count of completed quizzes grouped by {@link QuizConfig.GenerationMode}.
     */
    public Map<QuizConfig.GenerationMode, Integer> getQuizCountByMode() {
        Map<QuizConfig.GenerationMode, Integer> counts = new EnumMap<>(QuizConfig.GenerationMode.class);
        for (QuizConfig.GenerationMode mode : QuizConfig.GenerationMode.values()) {
            counts.put(mode, 0);
        }

        String sql = "SELECT generation_mode, COUNT(*) AS cnt FROM quiz_results GROUP BY generation_mode;";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                QuizConfig.GenerationMode mode = QuizConfig.GenerationMode.fromString(rs.getString("generation_mode"));
                counts.put(mode, rs.getInt("cnt"));
            }
            return counts;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query quiz count by mode.", e);
        }
    }

    /**
     * Returns chronological quiz scores ordered oldest-to-newest for {@code LineChart} trend plotting.
     */
    public List<PerformanceTrendPoint> getPerformanceTrendOverTime() {
        String sql = """
                SELECT id, quiz_title, timestamp, score_percentage, generation_mode,
                       correct_answers, total_questions
                FROM quiz_results
                ORDER BY timestamp ASC, id ASC;
                """;

        List<PerformanceTrendPoint> points = new ArrayList<>();
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                points.add(new PerformanceTrendPoint(
                        rs.getLong("id"),
                        rs.getString("quiz_title"),
                        parseTimestamp(rs.getString("timestamp")),
                        roundTwoDecimals(rs.getDouble("score_percentage")),
                        QuizConfig.GenerationMode.fromString(rs.getString("generation_mode")),
                        rs.getInt("correct_answers"),
                        rs.getInt("total_questions")
                ));
            }
            return points;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query performance trend over time.", e);
        }
    }

    /**
     * Returns accuracy percentage grouped by {@code topic_tag} across all stored questions.
     */
    public Map<String, Double> getAccuracyByTopic() {
        String sql = """
                SELECT COALESCE(NULLIF(TRIM(topic_tag), ''), 'General') AS topic,
                       SUM(CASE WHEN user_selected_index = correct_option_index THEN 1 ELSE 0 END) AS correct_cnt,
                       COUNT(*) AS total_cnt
                FROM quiz_questions
                GROUP BY topic
                ORDER BY total_cnt DESC, topic ASC;
                """;

        Map<String, Double> topicAccuracy = new LinkedHashMap<>();
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String topic = rs.getString("topic");
                int correctCnt = rs.getInt("correct_cnt");
                int totalCnt = rs.getInt("total_cnt");
                double accuracy = totalCnt > 0 ? roundTwoDecimals((correctCnt * 100.0) / totalCnt) : 0.0;
                topicAccuracy.put(topic, accuracy);
            }
            return topicAccuracy;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query accuracy by topic.", e);
        }
    }

    /**
     * Returns accuracy percentage grouped by {@code difficulty} across all stored questions.
     */
    public Map<String, Double> getAccuracyByDifficulty() {
        String sql = """
                SELECT COALESCE(NULLIF(TRIM(difficulty), ''), 'Medium') AS diff_level,
                       SUM(CASE WHEN user_selected_index = correct_option_index THEN 1 ELSE 0 END) AS correct_cnt,
                       COUNT(*) AS total_cnt
                FROM quiz_questions
                GROUP BY diff_level
                ORDER BY CASE LOWER(diff_level)
                    WHEN 'easy' THEN 1
                    WHEN 'medium' THEN 2
                    WHEN 'hard' THEN 3
                    ELSE 4
                END, diff_level ASC;
                """;

        Map<String, Double> difficultyAccuracy = new LinkedHashMap<>();
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String diff = rs.getString("diff_level");
                int correctCnt = rs.getInt("correct_cnt");
                int totalCnt = rs.getInt("total_cnt");
                double accuracy = totalCnt > 0 ? roundTwoDecimals((correctCnt * 100.0) / totalCnt) : 0.0;
                difficultyAccuracy.put(diff, accuracy);
            }
            return difficultyAccuracy;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query accuracy by difficulty.", e);
        }
    }

    /**
     * Fetches a complete {@link AnalyticsSummary} snapshot for dashboard rendering.
     */
    public AnalyticsSummary getAnalyticsSummary() {
        return new AnalyticsSummary(
                getTotalQuizzes(),
                getAverageScore(),
                getBestScore(),
                getTotalQuestionsAttempted(),
                getTotalTimeTakenSeconds(),
                getAnswerBreakdown(),
                getAccuracyByMode(),
                getQuizCountByMode(),
                getAccuracyByTopic(),
                getAccuracyByDifficulty(),
                getPerformanceTrendOverTime()
        );
    }

    private QuizResult mapQuizResult(ResultSet rs, List<Question> questions) throws SQLException {
        return new QuizResult(
                rs.getLong("id"),
                rs.getString("quiz_title"),
                QuizConfig.GenerationMode.fromString(rs.getString("generation_mode")),
                rs.getInt("total_questions"),
                rs.getInt("correct_answers"),
                rs.getInt("wrong_answers"),
                rs.getInt("skipped_answers"),
                rs.getDouble("score_percentage"),
                rs.getInt("time_taken_seconds"),
                parseTimestamp(rs.getString("timestamp")),
                questions
        );
    }

    private List<String> deserializeOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return Collections.emptyList();
        }
        List<String> parsed = gson.fromJson(optionsJson, STRING_LIST_TYPE);
        return parsed != null ? parsed : Collections.emptyList();
    }

    private static LocalDateTime parseTimestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDateTime.now();
        }
        return LocalDateTime.parse(raw, ISO_FORMATTER);
    }

    private static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record QuizResultHeader(
            long id,
            String quizTitle,
            QuizConfig.GenerationMode generationMode,
            int totalQuestions,
            int correctAnswers,
            int wrongAnswers,
            int skippedAnswers,
            double scorePercentage,
            int timeTakenSeconds,
            LocalDateTime timestamp
    ) {}
}
