package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.application.dto.CourseResponse;
import ca.yorku.eecs3311.coursepilot.application.dto.GroundedSource;
import ca.yorku.eecs3311.coursepilot.domain.model.Course;
import ca.yorku.eecs3311.coursepilot.domain.model.CourseDocument;
import ca.yorku.eecs3311.coursepilot.domain.model.ProcessingStatus;
import ca.yorku.eecs3311.coursepilot.domain.repository.ConceptMasteryRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.CourseRepository;
import ca.yorku.eecs3311.coursepilot.domain.repository.CourseDocumentRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ConceptMasteryServiceTest {
    private final CourseService courses = mock(CourseService.class);
    private final CourseRepository courseRepository = mock(CourseRepository.class);
    private final CourseDocumentRepository documentRepository = mock(CourseDocumentRepository.class);
    private final ConceptMasteryRepository masteryRepository = mock(ConceptMasteryRepository.class);
    private final GroundedQuestionService groundedQuestions = mock(GroundedQuestionService.class);
    private final ConceptMasteryService service = new ConceptMasteryService(courses, courseRepository,
            documentRepository, masteryRepository, groundedQuestions);
    private final Course course = new Course("BIO101", "Introductory Biology", null, null);

    @Test
    void partialAssessmentPersistsEvidenceAndMapsToDevelopingMastery() {
        when(courses.getCourse(1L)).thenReturn(new CourseResponse(1L, "BIO101", "Introductory Biology", "", null, null, null));
        when(courseRepository.findById(1L)).thenReturn(Optional.of(course));
        var sourceDocument = mock(CourseDocument.class);
        when(sourceDocument.getId()).thenReturn(22L);
        when(sourceDocument.getOriginalFilename()).thenReturn("Biology-Chapter-8.pdf");
        when(sourceDocument.getProcessingStatus()).thenReturn(ProcessingStatus.READY);
        when(documentRepository.findByIdAndCourseId(22L, 1L)).thenReturn(Optional.of(sourceDocument));
        when(masteryRepository.findByCourseIdAndTopicKey(1L, "photosynthesis")).thenReturn(Optional.empty());
        when(groundedQuestions.assessConcept(1L, "Photosynthesis", "The student response"))
                .thenReturn(new GroundedConceptAssessment("PARTIAL", "Good start; include carbon dioxide.",
                        "Name the inputs and outputs.", "The source lists light, water, and carbon dioxide as inputs.",
                        List.of(new GroundedSource("S1", 22L, "Biology-Chapter-8.pdf", 41L, 3, 2, 2, "internal"))));

        var result = service.assessAndUpdate(1L, "Photosynthesis", "The student response");

        assertThat(result.score()).isEqualTo(60);
        assertThat(result.status()).isEqualTo("DEVELOPING");
        assertThat(result.sourceDocument()).isEqualTo("Biology-Chapter-8.pdf");
        verify(masteryRepository).save(argThat(record -> record.getCourse() == course
                && record.getTopicKey().equals("photosynthesis") && record.getScore() == 60
                && record.getEvidenceDocumentId().equals(22L)));
    }

    @Test
    void noGroundedAssessmentDoesNotPersistMastery() {
        when(courses.getCourse(1L)).thenReturn(new CourseResponse(1L, "BIO101", "Introductory Biology", "", null, null, null));
        when(groundedQuestions.assessConcept(1L, "Photosynthesis", "The student response"))
                .thenThrow(new GroundedQuestionException("Course evidence was insufficient; mastery was not changed."));

        assertThrows(GroundedQuestionException.class,
                () -> service.assessAndUpdate(1L, "Photosynthesis", "The student response"));

        verifyNoInteractions(courseRepository);
        verifyNoInteractions(documentRepository);
        verifyNoInteractions(masteryRepository);
    }

    @Test
    void rejectsEvidenceFromAnotherCourseOrDeletedDocument() {
        when(courses.getCourse(1L)).thenReturn(new CourseResponse(1L, "BIO101", "Introductory Biology", "", null, null, null));
        when(groundedQuestions.assessConcept(1L, "Photosynthesis", "The student response"))
                .thenReturn(new GroundedConceptAssessment("CORRECT", "Correct.", "Review the equation.",
                        "The source describes the inputs and outputs.",
                        List.of(new GroundedSource("S1", 22L, "other-course.pdf", 41L, 3, 2, 2, "internal"))));
        when(documentRepository.findByIdAndCourseId(22L, 1L)).thenReturn(Optional.empty());

        assertThrows(GroundedQuestionException.class,
                () -> service.assessAndUpdate(1L, "Photosynthesis", "The student response"));

        verifyNoInteractions(courseRepository);
        verifyNoInteractions(masteryRepository);
    }
}
