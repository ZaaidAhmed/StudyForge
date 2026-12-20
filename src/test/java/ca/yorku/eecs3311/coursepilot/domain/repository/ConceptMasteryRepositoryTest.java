package ca.yorku.eecs3311.coursepilot.domain.repository;

import ca.yorku.eecs3311.coursepilot.CoursePilotApplication;
import ca.yorku.eecs3311.coursepilot.domain.model.ConceptMastery;
import ca.yorku.eecs3311.coursepilot.domain.model.Course;
import ca.yorku.eecs3311.coursepilot.domain.model.CourseDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ContextConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ContextConfiguration(classes = CoursePilotApplication.class)
class ConceptMasteryRepositoryTest {
    @Autowired CourseRepository courses;
    @Autowired CourseDocumentRepository documents;
    @Autowired ConceptMasteryRepository mastery;

    @Test
    void persistsCourseScopedMasteryAndFindsItByNormalizedTopic() {
        Course course = courses.saveAndFlush(new Course("BIO101", "Introductory Biology", "", null));
        CourseDocument source = documents.saveAndFlush(new CourseDocument(course, "photosynthesis.pdf",
                "stored-photosynthesis.pdf", "application/pdf", "PDF", "a".repeat(64), 500, 1, 1));
        mastery.saveAndFlush(new ConceptMastery(course, "photosynthesis", "Photosynthesis", 60,
                "DEVELOPING", "PARTIAL", source.getId(), source.getOriginalFilename(),
                "The source supports the learner's identified inputs."));

        ConceptMastery stored = mastery.findByCourseIdAndTopicKey(course.getId(), "photosynthesis").orElseThrow();
        assertThat(stored.getScore()).isEqualTo(60);
        assertThat(stored.getStatus()).isEqualTo("DEVELOPING");
        assertThat(stored.getEvidenceDocumentId()).isEqualTo(source.getId());
        assertThat(stored.getEvidenceDocumentName()).isEqualTo("photosynthesis.pdf");
        assertThat(mastery.findByCourseIdOrderByUpdatedAtDesc(course.getId())).containsExactly(stored);
    }
}
