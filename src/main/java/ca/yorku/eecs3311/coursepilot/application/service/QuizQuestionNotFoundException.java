package ca.yorku.eecs3311.coursepilot.application.service;

public class QuizQuestionNotFoundException extends RuntimeException {
    public QuizQuestionNotFoundException(String message) {
        super(message);
    }
}
