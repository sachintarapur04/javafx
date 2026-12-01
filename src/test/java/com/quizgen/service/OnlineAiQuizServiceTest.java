package com.quizgen.service;

import com.quizgen.config.AppConfig;
import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnlineAiQuizServiceTest {

    @Test
    void defaultsToGemini25FlashWhenEnvAndDotEnvAreUnset(@TempDir Path tempDir) {
        Path missingEnv = tempDir.resolve(".env");
        assertEquals("gemini-2.5-flash", AppConfig.getGeminiModel(null, missingEnv));
        assertEquals("gemini-2.5-flash", AppConfig.getGeminiModel("   ", missingEnv));
        assertEquals(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
                AppConfig.buildGenerateContentUrl(AppConfig.GEMINI_API_BASE_URL, AppConfig.getGeminiModel(null, missingEnv))
        );
    }

    @Test
    void usesConfiguredGeminiModelFromEnvOrDotEnv(@TempDir Path tempDir) throws Exception {
        Path dotEnv = tempDir.resolve(".env");
        Files.writeString(dotEnv, "GEMINI_MODEL=gemini-custom-test\n", StandardCharsets.UTF_8);

        assertEquals("gemini-custom-test", AppConfig.getGeminiModel(null, dotEnv));
        assertEquals("gemini-env-override", AppConfig.getGeminiModel("models/gemini-env-override", dotEnv));
    }

    @Test
    void sendsKeyInHeaderAndFallsBackDynamicallyViaModelsListOn404(@TempDir Path tempDir) throws Exception {
        Path dotEnv = tempDir.resolve(".env");
        Files.writeString(dotEnv, "GEMINI_API_KEY=test-header-secret\n", StandardCharsets.UTF_8);

        List<String> requestLog = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/v1beta/models", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getQuery();
            String apiKeyHeader = exchange.getRequestHeaders().getFirst("x-goog-api-key");

            assertNull(query, "API key must not be sent in query string");
            assertEquals("test-header-secret", apiKeyHeader);

            requestLog.add(exchange.getRequestMethod() + " " + path);

            if ("GET".equals(exchange.getRequestMethod()) && "/v1beta/models".equals(path)) {
                String modelsPayload = """
                        {
                          "models": [
                            {
                              "name": "models/text-embedding-004",
                              "supportedGenerationMethods": ["embedContent"]
                            },
                            {
                              "name": "models/gemini-2.5-flash",
                              "supportedGenerationMethods": ["generateContent"]
                            },
                            {
                              "name": "models/gemini-dynamic-alt",
                              "supportedGenerationMethods": ["generateContent", "countTokens"]
                            }
                          ]
                        }
                        """;
                byte[] resp = modelsPayload.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, resp.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(resp);
                }
                return;
            }

            if (path.endsWith("/gemini-2.5-flash:generateContent")) {
                byte[] notFound = "{\"error\":{\"message\":\"Model not found\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, notFound.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(notFound);
                }
                return;
            }

            if (path.endsWith("/gemini-dynamic-alt:generateContent")) {
                String ok = """
                        {
                          "candidates": [{
                            "content": {
                              "parts": [{
                                "text": "```json\\n[{\\"questionText\\":\\"What executes Java bytecode?\\",\\"options\\":[\\"JVM\\",\\"GCC\\",\\"SQLite\\",\\"Maven\\"],\\"correctOptionIndex\\":0,\\"explanation\\":\\"The JVM runs compiled bytecode.\\",\\"difficulty\\":\\"Easy\\",\\"topicTag\\":\\"Java\\"}]\\n```"
                              }]
                            }
                          }]
                        }
                        """;
                byte[] resp = ok.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, resp.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(resp);
                }
                return;
            }

            exchange.sendResponseHeaders(500, -1);
        });

        server.start();
        try {
            int port = server.getAddress().getPort();
            String baseUrl = "http://127.0.0.1:" + port + "/v1beta/models/";
            OnlineAiQuizService service = new OnlineAiQuizService(
                    HttpClient.newHttpClient(),
                    baseUrl,
                    "gemini-2.5-flash",
                    dotEnv
            );

            QuizConfig config = new QuizConfig(QuizConfig.GenerationMode.ONLINE_AI, 1, "Easy", 0, "");
            List<Question> questions = service.generateQuiz(
                    "The Java Virtual Machine (JVM) executes compiled Java bytecode across platforms.",
                    config
            );

            assertEquals(1, questions.size());
            assertEquals("JVM", questions.get(0).getCorrectOptionText());
            assertTrue(requestLog.contains("POST /v1beta/models/gemini-2.5-flash:generateContent"));
            assertTrue(requestLog.contains("GET /v1beta/models"));
            assertTrue(requestLog.contains("POST /v1beta/models/gemini-dynamic-alt:generateContent"));
        } finally {
            server.stop(0);
        }
    }
}
