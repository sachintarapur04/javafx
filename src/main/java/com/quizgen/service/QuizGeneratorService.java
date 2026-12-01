package com.quizgen.service;

import com.quizgen.model.Question;
import com.quizgen.model.QuizConfig;

import java.util.List;

/**
 * Contract for quiz generation engines capable of transforming study notes
 * into structured multiple-choice {@link Question} lists.
 */
public interface QuizGeneratorService {

    /**
     * Generates a list of multiple-choice questions from cleaned study notes.
     *
     * @param notesText the cleaned study notes text
     * @param config    generation parameters (question count, difficulty, mode, API key)
     * @return generated list of {@link Question} objects
     * @throws Exception if generation or external communication fails
     */
    List<Question> generateQuiz(String notesText, QuizConfig config) throws Exception;
}
