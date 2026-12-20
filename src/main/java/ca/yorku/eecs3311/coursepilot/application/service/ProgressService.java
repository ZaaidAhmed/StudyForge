package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.application.dto.ProgressSummary;
import ca.yorku.eecs3311.coursepilot.domain.model.FlashcardReview;
import ca.yorku.eecs3311.coursepilot.domain.model.QuizAttempt;
import ca.yorku.eecs3311.coursepilot.domain.repository.ConceptMasteryRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.FlashcardReviewRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.QuizAttemptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class ProgressService {
    private final CourseService courses;
    private final FlashcardReviewRepository reviews;
    private final QuizAttemptRepository attempts;
    private final ConceptMasteryRepository mastery;

    public ProgressService(CourseService courses, FlashcardReviewRepository reviews,
                           QuizAttemptRepository attempts, ConceptMasteryRepository mastery) {
        this.courses = courses;
        this.reviews = reviews;
        this.attempts = attempts;
        this.mastery = mastery;
    }

    @Transactional(readOnly = true)
    public ProgressSummary summarize(Long courseId) {
        var course = courses.getCourse(courseId);
        Map<String, List<Double>> values = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        int activityCount = 0;

        for (FlashcardReview review : reviews.findByCourseIdOrderByIdAsc(courseId)) {
            String topic = review.getFlashcard().getSources().isEmpty()
                    ? "Course material"
                    : review.getFlashcard().getSources().getFirst().getDocument().getOriginalFilename();
            double score = switch (review.getRating()) {
                case INCORRECT -> 20;
                case HARD -> 55;
                case GOOD -> 80;
                case EASY -> 100;
            };
            values.computeIfAbsent(topic, ignored -> new ArrayList<>()).add(score);
            activityCount++;
        }

        for (QuizAttempt attempt : attempts.findByCourseId(courseId)) {
            double score = attempt.getTotalCount() == 0 ? 0
                    : 100d * attempt.getCorrectCount() / attempt.getTotalCount();
            values.computeIfAbsent("Quiz performance", ignored -> new ArrayList<>()).add(score);
            activityCount++;
        }

        for (var record : mastery.findByCourseIdOrderByUpdatedAtDesc(courseId)) {
            values.computeIfAbsent(record.getTopicLabel(), ignored -> new ArrayList<>())
                    .add((double) record.getScore());
            activityCount++;
        }

        List<ProgressSummary.TopicProgress> topics = values.entrySet().stream()
                .map(entry -> {
                    double score = entry.getValue().stream().mapToDouble(Double::doubleValue)
                            .average().orElse(0);
                    return new ProgressSummary.TopicProgress(entry.getKey(), round(score), status(score),
                            entry.getValue().size());
                }).toList();
        double overall = topics.stream().mapToDouble(ProgressSummary.TopicProgress::score)
                .average().orElse(0);
        return new ProgressSummary(course.id(), course.name(), activityCount, round(overall),
                status(overall), topics);
    }

    private String status(double score) {
        return score < 60 ? "WEAK" : score < 80 ? "DEVELOPING" : "STRONG";
    }

    private double round(double value) {
        return Math.round(value * 10d) / 10d;
    }
}
