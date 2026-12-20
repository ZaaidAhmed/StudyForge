package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.domain.model.ConceptMastery;
import ca.yorku.eecs3311.coursepilot.domain.model.ProcessingStatus;
import ca.yorku.eecs3311.coursepilot.domain.repository.ConceptMasteryRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.CourseDocumentRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.CourseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Locale;

@Service
@Transactional
public class ConceptMasteryService {
    private final CourseService courses;
    private final CourseRepository courseRepository;
    private final CourseDocumentRepository documentRepository;
    private final ConceptMasteryRepository masteryRepository;
    private final GroundedQuestionService groundedQuestions;

    public ConceptMasteryService(CourseService courses, CourseRepository courseRepository,
                                 CourseDocumentRepository documentRepository,
                                 ConceptMasteryRepository masteryRepository,
                                 GroundedQuestionService groundedQuestions) {
        this.courses = courses;
        this.courseRepository = courseRepository;
        this.documentRepository = documentRepository;
        this.masteryRepository = masteryRepository;
        this.groundedQuestions = groundedQuestions;
    }

    public AssessmentResult assessAndUpdate(Long courseId, String concept, String learnerResponse) {
        courses.getCourse(courseId);
        String topic = clean(concept, 120, "A concept is required.");
        String key = key(topic);
        if (key.isBlank()) throw new IllegalArgumentException("A concept is required.");
        GroundedConceptAssessment assessment = groundedQuestions.assessConcept(courseId, topic, learnerResponse);
        int score = switch (assessment.assessment()) {
            case "CORRECT" -> 100;
            case "PARTIAL" -> 60;
            case "INCORRECT" -> 20;
            default -> throw new IllegalStateException("Unsupported concept assessment.");
        };
        String status = score < 60 ? "WEAK" : score < 80 ? "DEVELOPING" : "STRONG";
        var evidence = assessment.sources().getFirst();
        var sourceDocument = documentRepository.findByIdAndCourseId(evidence.documentId(), courseId)
                .filter(document -> document.getProcessingStatus() == ProcessingStatus.READY)
                .orElseThrow(() -> new GroundedQuestionException(
                        "The cited course material is no longer available; mastery was not changed."));
        var course = courseRepository.findById(courseId)
                .orElseThrow(() -> new CourseNotFoundException("Course not found: " + courseId));
        ConceptMastery mastery = masteryRepository.findByCourseIdAndTopicKey(courseId, key).orElse(null);
        if (mastery == null) {
            mastery = new ConceptMastery(course, key, topic, score, status, assessment.assessment(),
                    sourceDocument.getId(), sourceDocument.getOriginalFilename(), assessment.evidenceSummary());
        } else {
            mastery.update(topic, score, status, assessment.assessment(), sourceDocument.getId(),
                    sourceDocument.getOriginalFilename(), assessment.evidenceSummary());
        }
        masteryRepository.save(mastery);
        return new AssessmentResult(topic, score, status, assessment.assessment(), assessment.feedback(),
                assessment.nextActivity(), sourceDocument.getOriginalFilename(), evidence.pageStart(), evidence.pageEnd(),
                assessment.evidenceSummary());
    }

    private String key(String topic) {
        return Normalizer.normalize(topic.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", "-");
    }

    private String clean(String value, int maxLength, String message) {
        String cleaned = value == null ? "" : value.trim();
        if (cleaned.isBlank()) throw new IllegalArgumentException(message);
        if (cleaned.length() > maxLength) throw new IllegalArgumentException("The concept is too long.");
        return cleaned;
    }

    public record AssessmentResult(String concept, int score, String status, String assessment,
                                   String feedback, String nextActivity, String sourceDocument,
                                   Integer pageStart, Integer pageEnd, String evidenceSummary) { }
}
