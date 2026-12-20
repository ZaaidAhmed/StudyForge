package ca.yorku.eecs3311.coursepilot.domain.repository;

import ca.yorku.eecs3311.coursepilot.domain.model.ConceptMastery;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConceptMasteryRepository extends JpaRepository<ConceptMastery, Long> {
    List<ConceptMastery> findByCourseIdOrderByUpdatedAtDesc(Long courseId);
    Optional<ConceptMastery> findByCourseIdAndTopicKey(Long courseId, String topicKey);
}
