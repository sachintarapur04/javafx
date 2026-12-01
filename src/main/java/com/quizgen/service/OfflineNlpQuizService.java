package com.quizgen.service;

import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;
import opennlp.tools.postag.POSModel;
import opennlp.tools.postag.POSTaggerME;
import opennlp.tools.sentdetect.SentenceDetectorME;
import opennlp.tools.sentdetect.SentenceModel;
import opennlp.tools.tokenize.SimpleTokenizer;
import opennlp.tools.tokenize.Tokenizer;
import opennlp.tools.tokenize.TokenizerME;
import opennlp.tools.tokenize.TokenizerModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 100% offline Pure Java Quiz Generator using Apache OpenNLP (when external {@code .bin} models
 * are available under {@code models/} or classpath {@code /models/}) combined with a robust
 * built-in linguistic fallback tokenizer, sentence splitter, and keyword/concept extractor.
 */
public class OfflineNlpQuizService implements QuizGeneratorService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OfflineNlpQuizService.class);

    private static final List<String> SENTENCE_MODEL_CANDIDATES = List.of(
            "en-sent.bin", "opennlp-en-ud-ewt-sentence-1.0-1.9.3.bin"
    );
    private static final List<String> TOKEN_MODEL_CANDIDATES = List.of(
            "en-token.bin", "opennlp-en-ud-ewt-tokens-1.0-1.9.3.bin"
    );
    private static final List<String> POS_MODEL_CANDIDATES = List.of(
            "en-pos-maxent.bin", "opennlp-en-ud-ewt-pos-1.0-1.9.3.bin"
    );

    private static final Pattern DEFINITION_PATTERN = Pattern.compile(
            "^([A-Z][A-Za-z0-9\\-\\s]{1,50}?)\\s+(?:is defined as|refers to|is known as|stands for|means|is a|is an|is the|are)\\s+(.{18,220}?)[.!?]?$"
    );

    private static final Pattern NUMBER_PATTERN = Pattern.compile("^\\d+(?:\\.\\d+)?%?$");
    private static final Pattern ACRONYM_PATTERN = Pattern.compile("^[A-Z]{2,8}s?$");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(?:#{1,6}\\s+(.+)|([A-Z][A-Za-z0-9\\s\\-/&]{2,45}):)$");

    private static final Set<String> ABBREVIATIONS = Set.of(
            "e.g.", "i.e.", "etc.", "vs.", "dr.", "mr.", "mrs.", "ms.", "prof.",
            "fig.", "eq.", "no.", "vol.", "ch.", "sec.", "inc.", "ltd.", "st.", "al."
    );

    private static final Set<String> STOPWORDS = Set.of(
            "a", "about", "above", "across", "after", "again", "against", "all", "almost", "alone",
            "along", "already", "also", "although", "always", "am", "among", "an", "and", "another",
            "any", "anyone", "anything", "anywhere", "are", "around", "as", "at", "back", "be",
            "became", "because", "become", "becomes", "been", "before", "being", "below", "between",
            "both", "but", "by", "can", "cannot", "could", "did", "do", "does", "doing", "done",
            "down", "during", "each", "either", "else", "enough", "especially", "even", "ever",
            "every", "everyone", "everything", "example", "few", "first", "for", "from", "further",
            "get", "gets", "give", "given", "gives", "go", "goes", "going", "good", "got", "great",
            "had", "has", "have", "having", "he", "help", "helps", "her", "here", "hers", "herself",
            "high", "him", "himself", "his", "how", "however", "i", "if", "important", "in", "include",
            "includes", "including", "into", "is", "it", "its", "itself", "just", "keep", "keeps",
            "kind", "know", "known", "large", "last", "later", "least", "less", "let", "like",
            "likely", "long", "made", "make", "makes", "making", "many", "may", "me", "means",
            "might", "more", "most", "mostly", "much", "must", "my", "myself", "name", "named",
            "near", "need", "needs", "neither", "never", "new", "next", "no", "none", "nor", "not",
            "note", "notes", "nothing", "now", "number", "of", "off", "often", "on", "once", "one",
            "only", "onto", "or", "other", "others", "our", "ours", "ourselves", "out", "over",
            "own", "part", "particular", "per", "perhaps", "place", "provide", "provides", "put",
            "rather", "really", "refers", "same", "saw", "say", "says", "second", "see", "seem",
            "seems", "seen", "several", "shall", "she", "should", "show", "shows", "since", "small",
            "so", "some", "someone", "something", "sometimes", "still", "such", "take", "takes",
            "taken", "than", "that", "the", "their", "theirs", "them", "themselves", "then", "there",
            "therefore", "these", "they", "thing", "things", "think", "this", "those", "though",
            "three", "through", "throughout", "thus", "time", "to", "today", "together", "too",
            "toward", "towards", "two", "under", "until", "up", "upon", "us", "use", "used", "uses",
            "using", "usually", "various", "very", "via", "want", "was", "way", "ways", "we", "well",
            "were", "what", "whatever", "when", "whenever", "where", "whereas", "wherever", "whether",
            "which", "while", "who", "whom", "whose", "why", "will", "with", "within", "without",
            "work", "works", "would", "yet", "you", "your", "yours", "yourself"
    );

    private static final List<String> FACTUAL_MARKERS = List.of(
            "is defined as", "refers to", "known as", "stands for", "consists of", "means",
            "responsible for", "allows", "enables", "causes", "produces", "stores", "converts",
            "contains", "requires", "because", "therefore", "between", "called", "developed",
            "invented", "discovered", "uses", "provides", "supports", "represents", "performs"
    );

    private static final List<String> GENERIC_ACADEMIC_DISTRACTORS = List.of(
            "Dynamic Abstraction", "Sequential Buffer", "Heuristic Indexing", "Structural Equilibrium",
            "Asynchronous Dispatch", "Modular Encapsulation", "Adaptive Threshold", "Linear Interpolation",
            "Deterministic State", "Recursive Partitioning", "Semantic Cohesion", "Temporal Locality"
    );

    private final SentenceDetectorME openNlpSentenceDetector;
    private final Tokenizer openNlpTokenizer;
    private final POSTaggerME openNlpPosTagger;
    private final Random random;

    public OfflineNlpQuizService() {
        this(Path.of("models"), new Random());
    }

    public OfflineNlpQuizService(Path modelsDirectory, Random random) {
        this.random = random != null ? random : new Random();
        this.openNlpSentenceDetector = loadSentenceDetector(modelsDirectory);
        this.openNlpTokenizer = loadTokenizer(modelsDirectory);
        this.openNlpPosTagger = loadPosTagger(modelsDirectory);

        LOGGER.info("OfflineNlpQuizService initialized (OpenNLP SentenceModel={}, TokenizerModel={}, POSModel={}).",
                openNlpSentenceDetector != null,
                !(openNlpTokenizer instanceof SimpleTokenizer),
                openNlpPosTagger != null);
    }

    @Override
    public List<Question> generateQuiz(String notesText, QuizConfig config) throws Exception {
        if (notesText == null || notesText.isBlank()) {
            throw new IllegalArgumentException("Study notes must not be empty.");
        }

        QuizConfig effectiveConfig = config != null ? config : new QuizConfig();
        int requestedCount = Math.max(1, effectiveConfig.getNumberOfQuestions());
        String requestedDifficulty = effectiveConfig.getDifficulty();

        // 1. Extract tagged sentences (preserving section headings as topic tags)
        List<TaggedSentence> sentences = extractTaggedSentences(notesText);
        if (sentences.isEmpty()) {
            throw new IllegalArgumentException(
                    "Could not extract enough complete factual sentences from the provided notes."
            );
        }

        // 2. Compute corpus term document frequencies for TF-ISF scoring and build global distractor pool
        Map<String, Integer> termSentenceFreq = new HashMap<>();
        List<List<CandidateTerm>> sentenceTermsList = new ArrayList<>(sentences.size());
        Map<String, CandidateTerm> globalTermPool = new LinkedHashMap<>();

        for (TaggedSentence ts : sentences) {
            List<CandidateTerm> terms = extractCandidateTerms(ts.text());
            sentenceTermsList.add(terms);

            Set<String> seenInSentence = new HashSet<>();
            for (CandidateTerm term : terms) {
                String key = term.normalized();
                if (seenInSentence.add(key)) {
                    termSentenceFreq.merge(key, 1, Integer::sum);
                }
                globalTermPool.putIfAbsent(key, term);
            }
        }

        String fallbackDocTopic = determineDocumentTopic(globalTermPool, termSentenceFreq);

        // 3. Build scored candidate sentence entries
        List<ScoredSentence> scoredSentences = new ArrayList<>();
        for (int i = 0; i < sentences.size(); i++) {
            TaggedSentence ts = sentences.get(i);
            List<CandidateTerm> terms = sentenceTermsList.get(i);
            if (terms.isEmpty()) {
                continue;
            }
            double score = scoreSentence(ts.text(), terms, termSentenceFreq, sentences.size());
            String topic = ts.topicTag().isBlank() ? fallbackDocTopic : ts.topicTag();
            scoredSentences.add(new ScoredSentence(ts.text(), topic, terms, score));
        }

        if (scoredSentences.isEmpty()) {
            throw new IllegalArgumentException(
                    "Unable to identify key terms or concepts from the provided notes."
            );
        }

        // Sort highest-value factual sentences first, adjusted lightly by requested difficulty
        scoredSentences.sort(buildDifficultyComparator(requestedDifficulty));

        List<Question> generatedQuestions = new ArrayList<>();
        Set<String> usedAnswers = new HashSet<>();
        Set<Integer> usedSentenceHashes = new HashSet<>();
        List<CandidateTerm> allPoolTerms = new ArrayList<>(globalTermPool.values());

        // Pass 1: One distinct high-value question per unique sentence & answer concept
        for (int i = 0; i < scoredSentences.size() && generatedQuestions.size() < requestedCount; i++) {
            ScoredSentence entry = scoredSentences.get(i);
            String difficultyLabel = resolveQuestionDifficulty(requestedDifficulty, entry, generatedQuestions.size());

            Question question = buildQuestionFromSentence(
                    entry,
                    allPoolTerms,
                    termSentenceFreq,
                    usedAnswers,
                    difficultyLabel
            );
            if (question != null) {
                generatedQuestions.add(question);
                usedSentenceHashes.add(entry.text().hashCode());
            }
        }

        // Pass 2: If notes are short and more questions were requested, extract secondary distinct targets
        if (generatedQuestions.size() < requestedCount) {
            for (ScoredSentence entry : scoredSentences) {
                if (generatedQuestions.size() >= requestedCount) {
                    break;
                }
                String difficultyLabel = resolveQuestionDifficulty(requestedDifficulty, entry, generatedQuestions.size());
                Question secondary = buildQuestionFromSentence(
                        entry,
                        allPoolTerms,
                        termSentenceFreq,
                        usedAnswers,
                        difficultyLabel
                );
                if (secondary != null) {
                    generatedQuestions.add(secondary);
                }
            }
        }

        if (generatedQuestions.isEmpty()) {
            throw new IllegalStateException(
                    "Offline NLP engine could not form valid multiple-choice questions from these notes. "
                            + "Please add more descriptive sentences or switch to Online AI mode."
            );
        }

        LOGGER.info("Offline NLP engine generated {} questions from {} sentences.",
                generatedQuestions.size(), sentences.size());
        return generatedQuestions;
    }

    private List<TaggedSentence> extractTaggedSentences(String notesText) {
        List<TaggedSentence> result = new ArrayList<>();
        String currentTopic = "";
        String[] rawLines = notesText.split("\n");
        StringBuilder paragraphBuffer = new StringBuilder();

        for (String rawLine : rawLines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                flushParagraph(paragraphBuffer, currentTopic, result);
                continue;
            }

            Matcher headingMatcher = HEADING_PATTERN.matcher(line);
            if (headingMatcher.matches() && line.split("\\s+").length <= 8) {
                flushParagraph(paragraphBuffer, currentTopic, result);
                String heading = headingMatcher.group(1) != null ? headingMatcher.group(1) : headingMatcher.group(2);
                currentTopic = cleanTopicLabel(heading);
                continue;
            }

            // Treat standalone bullet items as individual statements so they don't merge into giant run-ons
            if (line.matches("^(?:[-*•]|\\d+[.)])\\s+.*")) {
                flushParagraph(paragraphBuffer, currentTopic, result);
                String cleanedBullet = line.replaceFirst("^(?:[-*•]|\\d+[.)])\\s+", "").trim();
                for (String s : splitIntoSentences(cleanedBullet)) {
                    addIfValidSentence(s, currentTopic, result);
                }
                continue;
            }

            if (paragraphBuffer.length() > 0) {
                paragraphBuffer.append(' ');
            }
            paragraphBuffer.append(line);
        }
        flushParagraph(paragraphBuffer, currentTopic, result);
        return result;
    }

    private void flushParagraph(StringBuilder buffer, String topic, List<TaggedSentence> out) {
        if (buffer.length() == 0) {
            return;
        }
        String paragraph = buffer.toString().trim();
        buffer.setLength(0);
        for (String sentence : splitIntoSentences(paragraph)) {
            addIfValidSentence(sentence, topic, out);
        }
    }

    private void addIfValidSentence(String rawSentence, String topic, List<TaggedSentence> out) {
        String s = rawSentence.trim();
        if (s.length() < 35 || s.length() > 360) {
            return;
        }
        if (s.endsWith("?")) {
            return;
        }
        String[] words = s.split("\\s+");
        if (words.length < 6 || words.length > 55) {
            return;
        }
        out.add(new TaggedSentence(s, topic));
    }

    /**
     * Uses OpenNLP {@link SentenceDetectorME} if loaded, otherwise uses an abbreviation-aware pure Java splitter.
     */
    String[] splitIntoSentences(String text) {
        if (openNlpSentenceDetector != null) {
            return openNlpSentenceDetector.sentDetect(text);
        }

        List<String> sentences = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int len = text.length();

        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            current.append(ch);

            if (ch == '.' || ch == '!' || ch == '?') {
                // Check decimal number like 3.14
                if (ch == '.' && i > 0 && i + 1 < len
                        && Character.isDigit(text.charAt(i - 1))
                        && Character.isDigit(text.charAt(i + 1))) {
                    continue;
                }
                // Check known abbreviation ending before whitespace
                if (ch == '.' && endsWithAbbreviation(current)) {
                    continue;
                }
                // Boundary if followed by end of string or whitespace + uppercase/digit/quote
                boolean atEnd = (i == len - 1);
                boolean followedBySpaceAndStart = (i + 2 < len
                        && Character.isWhitespace(text.charAt(i + 1))
                        && (Character.isUpperCase(text.charAt(i + 2))
                        || Character.isDigit(text.charAt(i + 2))
                        || text.charAt(i + 2) == '"'
                        || text.charAt(i + 2) == '('));

                if (atEnd || followedBySpaceAndStart) {
                    String candidate = current.toString().trim();
                    if (!candidate.isEmpty()) {
                        sentences.add(candidate);
                    }
                    current.setLength(0);
                }
            }
        }

        if (current.length() > 0) {
            String trailing = current.toString().trim();
            if (!trailing.isEmpty()) {
                sentences.add(trailing);
            }
        }
        return sentences.toArray(String[]::new);
    }

    private boolean endsWithAbbreviation(StringBuilder current) {
        String lower = current.toString().toLowerCase(Locale.ROOT);
        for (String abbr : ABBREVIATIONS) {
            if (lower.endsWith(abbr)) {
                int startIdx = lower.length() - abbr.length();
                if (startIdx == 0 || !Character.isLetter(lower.charAt(startIdx - 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Extracts key nouns, proper noun phrases, acronyms, numbers, and domain terms from a sentence.
     * Uses OpenNLP POS tagging when available and augments/falls back via pure Java linguistic rules.
     */
    private List<CandidateTerm> extractCandidateTerms(String sentence) {
        String[] tokens = openNlpTokenizer.tokenize(sentence);
        String[] posTags = openNlpPosTagger != null ? openNlpPosTagger.tag(tokens) : null;

        Map<String, CandidateTerm> found = new LinkedHashMap<>();

        // 1. Definition subject extraction (e.g., "Polymorphism is defined as...")
        Matcher defMatcher = DEFINITION_PATTERN.matcher(sentence);
        if (defMatcher.matches()) {
            String subject = defMatcher.group(1).trim();
            if (isValidCandidatePhrase(subject)) {
                TermCategory cat = classifyTerm(subject);
                found.put(subject.toLowerCase(Locale.ROOT), new CandidateTerm(subject, cat, 3.0));
            }
        }

        // 2. If OpenNLP POS tagger is loaded, extract tagged nouns, proper nouns, and numbers
        if (posTags != null && posTags.length == tokens.length) {
            extractFromPosTags(tokens, posTags, found);
        }

        // 3. Built-in pure Java linguistic extraction (also enriches OpenNLP results with multi-word phrases/acronyms)
        extractWithLinguisticHeuristics(tokens, found);

        return new ArrayList<>(found.values());
    }

    private void extractFromPosTags(String[] tokens, String[] tags, Map<String, CandidateTerm> found) {
        int i = 0;
        while (i < tokens.length) {
            String tag = tags[i];
            if ("NNP".equals(tag) || "NNPS".equals(tag) || "PROPN".equals(tag)) {
                StringBuilder phrase = new StringBuilder(tokens[i]);
                int j = i + 1;
                while (j < tokens.length && j - i < 3
                        && ("NNP".equals(tags[j]) || "NNPS".equals(tags[j]) || "PROPN".equals(tags[j]))) {
                    phrase.append(' ').append(tokens[j]);
                    j++;
                }
                String term = phrase.toString().trim();
                if (isValidCandidatePhrase(term)) {
                    found.putIfAbsent(term.toLowerCase(Locale.ROOT),
                            new CandidateTerm(term, classifyTerm(term), 2.4));
                }
                i = j;
                continue;
            }
            if (("NN".equals(tag) || "NNS".equals(tag) || "NOUN".equals(tag)) && isValidSingleToken(tokens[i])) {
                String term = tokens[i];
                found.putIfAbsent(term.toLowerCase(Locale.ROOT),
                        new CandidateTerm(term, TermCategory.CONCEPT, 1.8));
            } else if (("CD".equals(tag) || "NUM".equals(tag)) && NUMBER_PATTERN.matcher(tokens[i]).matches()) {
                found.putIfAbsent(tokens[i].toLowerCase(Locale.ROOT),
                        new CandidateTerm(tokens[i], TermCategory.NUMBER, 1.7));
            }
            i++;
        }
    }

    private void extractWithLinguisticHeuristics(String[] tokens, Map<String, CandidateTerm> found) {
        int i = 0;
        while (i < tokens.length) {
            String tok = tokens[i];

            // Acronyms (CPU, SQL, HTTP, JVM)
            if (ACRONYM_PATTERN.matcher(tok).matches()) {
                found.putIfAbsent(tok.toLowerCase(Locale.ROOT),
                        new CandidateTerm(tok, TermCategory.ACRONYM, 2.5));
                i++;
                continue;
            }

            // Numbers / Years / Percentages
            if (NUMBER_PATTERN.matcher(tok).matches() && (tok.length() >= 2 || tok.endsWith("%"))) {
                found.putIfAbsent(tok.toLowerCase(Locale.ROOT),
                        new CandidateTerm(tok, TermCategory.NUMBER, 1.7));
                i++;
                continue;
            }

            // Capitalized multi-word phrases (avoid sentence-initial single common word)
            if (isCapitalizedWord(tok) && (i > 0 || !STOPWORDS.contains(tok.toLowerCase(Locale.ROOT)))) {
                StringBuilder phrase = new StringBuilder(tok);
                int j = i + 1;
                while (j < tokens.length && j - i < 3 && isCapitalizedWord(tokens[j])) {
                    phrase.append(' ').append(tokens[j]);
                    j++;
                }
                String candidate = phrase.toString();
                if (j - i >= 2 && isValidCandidatePhrase(candidate)) {
                    found.putIfAbsent(candidate.toLowerCase(Locale.ROOT),
                            new CandidateTerm(candidate, TermCategory.PROPER_PHRASE, 2.5));
                    i = j;
                    continue;
                } else if (i > 0 && isValidSingleToken(tok)) {
                    found.putIfAbsent(tok.toLowerCase(Locale.ROOT),
                            new CandidateTerm(tok, TermCategory.PROPER_PHRASE, 2.0));
                }
            }

            // Domain lowercase / technical words
            if (isValidSingleToken(tok)) {
                double weight = computeTokenLinguisticWeight(tok);
                if (weight >= 1.2) {
                    found.putIfAbsent(tok.toLowerCase(Locale.ROOT),
                            new CandidateTerm(tok, TermCategory.CONCEPT, weight));
                }
            }
            i++;
        }
    }

    private double computeTokenLinguisticWeight(String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        if (STOPWORDS.contains(lower) || token.length() < 4) {
            return 0.0;
        }
        double score = 1.0;
        if (token.length() >= 7) {
            score += 0.4;
        }
        if (token.contains("-") || hasInternalUppercase(token)) {
            score += 0.7;
        }
        if (lower.endsWith("tion") || lower.endsWith("sion") || lower.endsWith("ment")
                || lower.endsWith("ity") || lower.endsWith("ism") || lower.endsWith("ology")
                || lower.endsWith("ware") || lower.endsWith("graph") || lower.endsWith("metry")) {
            score += 0.6;
        }
        return score;
    }

    private boolean isValidCandidatePhrase(String phrase) {
        if (phrase == null || phrase.isBlank() || phrase.length() < 3 || phrase.length() > 45) {
            return false;
        }
        String[] parts = phrase.split("\\s+");
        if (parts.length > 4) {
            return false;
        }
        boolean hasNonStopword = false;
        for (String p : parts) {
            if (!STOPWORDS.contains(p.toLowerCase(Locale.ROOT)) && p.length() > 1) {
                hasNonStopword = true;
                break;
            }
        }
        return hasNonStopword;
    }

    private boolean isValidSingleToken(String token) {
        if (token == null || token.length() < 3) {
            return false;
        }
        if (!token.matches("[A-Za-z][A-Za-z0-9\\-]*")) {
            return false;
        }
        return !STOPWORDS.contains(token.toLowerCase(Locale.ROOT));
    }

    private boolean isCapitalizedWord(String token) {
        return token != null
                && token.length() >= 2
                && Character.isUpperCase(token.charAt(0))
                && token.matches("[A-Za-z0-9\\-]+");
    }

    private boolean hasInternalUppercase(String token) {
        for (int i = 1; i < token.length(); i++) {
            if (Character.isUpperCase(token.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private TermCategory classifyTerm(String term) {
        if (NUMBER_PATTERN.matcher(term).matches()) {
            return TermCategory.NUMBER;
        }
        if (ACRONYM_PATTERN.matcher(term).matches()) {
            return TermCategory.ACRONYM;
        }
        if (Character.isUpperCase(term.charAt(0))) {
            return TermCategory.PROPER_PHRASE;
        }
        return TermCategory.CONCEPT;
    }

    private double scoreSentence(String sentence,
                                 List<CandidateTerm> terms,
                                 Map<String, Integer> termSentenceFreq,
                                 int totalSentences) {
        double score = 0.0;
        String lower = sentence.toLowerCase(Locale.ROOT);

        for (String marker : FACTUAL_MARKERS) {
            if (lower.contains(marker)) {
                score += 2.5;
                break;
            }
        }
        if (DEFINITION_PATTERN.matcher(sentence).matches()) {
            score += 3.0;
        }

        // Reward sentences containing rare/informative terms (TF-ISF approximation)
        double termRaritySum = 0.0;
        for (CandidateTerm t : terms) {
            int freq = Math.max(1, termSentenceFreq.getOrDefault(t.normalized(), 1));
            double isf = Math.log(1.0 + ((double) totalSentences / freq));
            termRaritySum += t.baseWeight() * isf;
        }
        score += Math.min(8.0, termRaritySum / Math.max(1, terms.size()) * 2.0);

        // Ideal sentence length sweet spot (70 - 200 chars)
        int len = sentence.length();
        if (len >= 65 && len <= 220) {
            score += 1.5;
        }
        return score;
    }

    private Comparator<ScoredSentence> buildDifficultyComparator(String requestedDifficulty) {
        String diff = requestedDifficulty != null ? requestedDifficulty.toLowerCase(Locale.ROOT) : "medium";
        return (a, b) -> {
            if ("easy".equals(diff)) {
                double scoreA = a.score() - (a.text().length() > 180 ? 2.0 : 0.0);
                double scoreB = b.score() - (b.text().length() > 180 ? 2.0 : 0.0);
                return Double.compare(scoreB, scoreA);
            }
            if ("hard".equals(diff)) {
                double scoreA = a.score() + (a.text().length() > 130 ? 1.8 : 0.0);
                double scoreB = b.score() + (b.text().length() > 130 ? 1.8 : 0.0);
                return Double.compare(scoreB, scoreA);
            }
            return Double.compare(b.score(), a.score());
        };
    }

    private String resolveQuestionDifficulty(String requestedDifficulty, ScoredSentence entry, int index) {
        if (requestedDifficulty == null || requestedDifficulty.isBlank() || "Mixed".equalsIgnoreCase(requestedDifficulty)) {
            int mod = index % 3;
            if (mod == 0) return "Easy";
            if (mod == 1) return "Medium";
            return "Hard";
        }
        return requestedDifficulty;
    }

    private Question buildQuestionFromSentence(ScoredSentence entry,
                                                 List<CandidateTerm> allPoolTerms,
                                                 Map<String, Integer> termSentenceFreq,
                                                 Set<String> usedAnswers,
                                                 String difficultyLabel) {
        // Rank candidate targets inside this sentence
        List<CandidateTerm> rankedTargets = new ArrayList<>(entry.terms());
        rankedTargets.sort((t1, t2) -> {
            double s1 = t1.baseWeight() / Math.sqrt(Math.max(1, termSentenceFreq.getOrDefault(t1.normalized(), 1)));
            double s2 = t2.baseWeight() / Math.sqrt(Math.max(1, termSentenceFreq.getOrDefault(t2.normalized(), 1)));
            return Double.compare(s2, s1);
        });

        for (CandidateTerm target : rankedTargets) {
            if (usedAnswers.contains(target.normalized())) {
                continue;
            }

            String questionPrompt = formatQuestionPrompt(entry.text(), target.text());
            if (questionPrompt == null) {
                continue;
            }

            List<String> distractors = selectDistractors(target, questionPrompt, allPoolTerms, difficultyLabel);
            if (distractors.size() < 3) {
                continue;
            }

            List<String> options = new ArrayList<>(4);
            options.add(target.text());
            options.addAll(distractors.subList(0, 3));
            Collections.shuffle(options, random);

            int correctIndex = options.indexOf(target.text());
            String topicTag = entry.topicTag().isBlank() ? inferTopicFromTerms(rankedTargets) : entry.topicTag();
            String explanation = "From study notes: \"" + entry.text() + "\"";

            usedAnswers.add(target.normalized());
            return new Question(
                    questionPrompt,
                    options,
                    correctIndex,
                    explanation,
                    difficultyLabel,
                    topicTag,
                    Question.UNANSWERED_INDEX
            );
        }
        return null;
    }

    /**
     * Formats either a definition identification question or a cloze fill-in-the-blank question.
     */
    private String formatQuestionPrompt(String sentence, String targetText) {
        Matcher defMatcher = DEFINITION_PATTERN.matcher(sentence);
        if (defMatcher.matches()) {
            String subject = defMatcher.group(1).trim();
            String predicate = defMatcher.group(2).trim();
            if (subject.equalsIgnoreCase(targetText) && predicate.length() >= 18) {
                return "Based on your notes, which term is described as: \"" + predicate + "\"?";
            }
        }

        // Cloze blank replacement at exact token boundaries
        String escaped = Pattern.quote(targetText);
        Pattern wordBoundary = Pattern.compile("(?<![A-Za-z0-9])" + escaped + "(?![A-Za-z0-9])");
        Matcher m = wordBoundary.matcher(sentence);
        if (!m.find()) {
            return null;
        }
        String clozeSentence = m.replaceFirst("_____");
        if (clozeSentence.equals(sentence)) {
            return null;
        }
        return "Complete the statement from your notes:\n\"" + clozeSentence + "\"";
    }

    private List<String> selectDistractors(CandidateTerm target,
                                           String questionPrompt,
                                           List<CandidateTerm> allPoolTerms,
                                           String difficultyLabel) {
        String promptLower = questionPrompt.toLowerCase(Locale.ROOT);
        String targetLower = target.normalized();

        List<ScoredDistractor> candidates = new ArrayList<>();
        for (CandidateTerm poolTerm : allPoolTerms) {
            String candLower = poolTerm.normalized();
            if (candLower.equals(targetLower)
                    || candLower.contains(targetLower)
                    || targetLower.contains(candLower)) {
                continue;
            }
            // Avoid giving away or duplicating a term visible right inside the question prompt
            if (promptLower.contains(candLower)) {
                continue;
            }

            double score = 0.0;
            if (poolTerm.category() == target.category()) {
                score += 50.0;
            }
            int wordCountDiff = Math.abs(wordCount(poolTerm.text()) - wordCount(target.text()));
            if (wordCountDiff == 0) {
                score += 25.0;
            } else {
                score -= wordCountDiff * 8.0;
            }

            int lenDiff = Math.abs(poolTerm.text().length() - target.text().length());
            score += Math.max(0.0, 20.0 - lenDiff);

            if ("Hard".equalsIgnoreCase(difficultyLabel) && poolTerm.category() == target.category()) {
                score += 15.0;
            }

            candidates.add(new ScoredDistractor(poolTerm.text(), score));
        }

        candidates.sort((a, b) -> Double.compare(b.score(), a.score()));

        List<String> selected = new ArrayList<>(3);
        Set<String> selectedNormalized = new HashSet<>();
        selectedNormalized.add(targetLower);

        for (ScoredDistractor cand : candidates) {
            String norm = cand.text().toLowerCase(Locale.ROOT);
            if (selectedNormalized.add(norm)) {
                selected.add(cand.text());
            }
            if (selected.size() == 3) {
                break;
            }
        }

        // Deterministic pure-Java fallback distractors if a very brief note has < 3 other document terms
        if (selected.size() < 3) {
            fillFallbackDistractors(target, selected, selectedNormalized, promptLower);
        }
        return selected;
    }

    private void fillFallbackDistractors(CandidateTerm target,
                                         List<String> selected,
                                         Set<String> selectedNormalized,
                                         String promptLower) {
        if (target.category() == TermCategory.NUMBER) {
            boolean isPercent = target.text().endsWith("%");
            String numericPart = isPercent
                    ? target.text().substring(0, target.text().length() - 1)
                    : target.text();
            try {
                if (numericPart.contains(".")) {
                    double base = Double.parseDouble(numericPart);
                    double[] deltas = {-1.5, 1.5, 3.0, -0.5, 5.0};
                    for (double d : deltas) {
                        double val = Math.max(0.1, Math.round((base + d) * 100.0) / 100.0);
                        String formatted = val + (isPercent ? "%" : "");
                        if (selectedNormalized.add(formatted.toLowerCase(Locale.ROOT))) {
                            selected.add(formatted);
                        }
                        if (selected.size() == 3) return;
                    }
                } else {
                    int base = Integer.parseInt(numericPart);
                    int step = base >= 1000 ? 10 : (base >= 50 ? 5 : 2);
                    int[] offsets = {-step, step, step * 2, -step * 2, step * 3};
                    for (int offset : offsets) {
                        int val = Math.max(1, base + offset);
                        if (isPercent) {
                            val = Math.min(100, val);
                        }
                        String formatted = val + (isPercent ? "%" : "");
                        if (selectedNormalized.add(formatted.toLowerCase(Locale.ROOT))) {
                            selected.add(formatted);
                        }
                        if (selected.size() == 3) return;
                    }
                }
            } catch (NumberFormatException ignored) {
                // Fall through to general distractors
            }
        }

        List<String> shuffledFallbacks = new ArrayList<>(GENERIC_ACADEMIC_DISTRACTORS);
        Collections.shuffle(shuffledFallbacks, random);
        for (String fallback : shuffledFallbacks) {
            String lower = fallback.toLowerCase(Locale.ROOT);
            if (!promptLower.contains(lower) && selectedNormalized.add(lower)) {
                selected.add(fallback);
            }
            if (selected.size() == 3) {
                break;
            }
        }
    }

    private String determineDocumentTopic(Map<String, CandidateTerm> globalPool, Map<String, Integer> freqMap) {
        return globalPool.values().stream()
                .max(Comparator.comparingDouble(t -> t.baseWeight() * freqMap.getOrDefault(t.normalized(), 1)))
                .map(t -> cleanTopicLabel(t.text()))
                .orElse("General");
    }

    private String inferTopicFromTerms(List<CandidateTerm> terms) {
        if (terms.isEmpty()) {
            return "General";
        }
        return cleanTopicLabel(terms.get(0).text());
    }

    private String cleanTopicLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "General";
        }
        String cleaned = raw.replaceAll("^[#*\\-:\\s]+|[#*\\-:\\s]+$", "").trim();
        if (cleaned.length() > 32) {
            cleaned = cleaned.substring(0, 32).trim();
        }
        return cleaned.isEmpty() ? "General" : cleaned;
    }

    private int wordCount(String text) {
        return text.trim().split("\\s+").length;
    }

    private SentenceDetectorME loadSentenceDetector(Path modelsDir) {
        for (String filename : SENTENCE_MODEL_CANDIDATES) {
            try (InputStream is = openModelStream(modelsDir, filename)) {
                if (is != null) {
                    LOGGER.info("Loaded OpenNLP SentenceModel: {}", filename);
                    return new SentenceDetectorME(new SentenceModel(is));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to load OpenNLP SentenceModel {}: {}", filename, e.getMessage());
            }
        }
        return null;
    }

    private Tokenizer loadTokenizer(Path modelsDir) {
        for (String filename : TOKEN_MODEL_CANDIDATES) {
            try (InputStream is = openModelStream(modelsDir, filename)) {
                if (is != null) {
                    LOGGER.info("Loaded OpenNLP TokenizerModel: {}", filename);
                    return new TokenizerME(new TokenizerModel(is));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to load OpenNLP TokenizerModel {}: {}", filename, e.getMessage());
            }
        }
        return SimpleTokenizer.INSTANCE;
    }

    private POSTaggerME loadPosTagger(Path modelsDir) {
        for (String filename : POS_MODEL_CANDIDATES) {
            try (InputStream is = openModelStream(modelsDir, filename)) {
                if (is != null) {
                    LOGGER.info("Loaded OpenNLP POSModel: {}", filename);
                    return new POSTaggerME(new POSModel(is));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to load OpenNLP POSModel {}: {}", filename, e.getMessage());
            }
        }
        return null;
    }

    private InputStream openModelStream(Path modelsDir, String filename) throws IOException {
        if (modelsDir != null) {
            Path diskPath = modelsDir.resolve(filename);
            if (Files.exists(diskPath) && Files.isRegularFile(diskPath)) {
                return Files.newInputStream(diskPath);
            }
        }
        return getClass().getResourceAsStream("/models/" + filename);
    }

    private enum TermCategory {
        NUMBER,
        ACRONYM,
        PROPER_PHRASE,
        CONCEPT
    }

    private record TaggedSentence(String text, String topicTag) {}

    private record CandidateTerm(String text, TermCategory category, double baseWeight) {
        String normalized() {
            return text.toLowerCase(Locale.ROOT);
        }
    }

    private record ScoredSentence(String text, String topicTag, List<CandidateTerm> terms, double score) {}

    private record ScoredDistractor(String text, double score) {}
}
