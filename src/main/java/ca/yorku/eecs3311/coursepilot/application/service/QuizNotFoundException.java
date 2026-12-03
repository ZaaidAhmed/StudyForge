package ca.yorku.eecs3311.coursepilot.application.service;

public class QuizNotFoundException extends RuntimeException {
    public QuizNotFoundException(String message) {
        super(message);
    }
}
