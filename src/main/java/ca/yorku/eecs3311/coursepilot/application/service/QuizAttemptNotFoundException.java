package ca.yorku.eecs3311.coursepilot.application.service;

public class QuizAttemptNotFoundException extends RuntimeException {
    public QuizAttemptNotFoundException(String message) {
        super(message);
    }
}
