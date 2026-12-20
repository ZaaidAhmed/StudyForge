package ca.yorku.eecs3311.coursepilot.domain.model;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "concept_mastery", uniqueConstraints =
        @UniqueConstraint(name = "uk_concept_mastery_course_topic", columnNames = {"course_id", "topic_key"}))
public class ConceptMastery {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "topic_key", nullable = false, length = 120)
    private String topicKey;

    @Column(name = "topic_label", nullable = false, length = 160)
    private String topicLabel;

    @Column(nullable = false)
    private int score;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "assessment_kind", nullable = false, length = 16)
    private String assessmentKind;

    @Column(name = "evidence_document_id", nullable = false)
    private Long evidenceDocumentId;

    @Column(name = "evidence_document_name", nullable = false, length = 255)
    private String evidenceDocumentName;

    @Column(name = "evidence_summary", nullable = false, length = 1200)
    private String evidenceSummary;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ConceptMastery() { }

    public ConceptMastery(Course course, String topicKey, String topicLabel, int score,
                          String status, String assessmentKind, Long evidenceDocumentId,
                          String evidenceDocumentName, String evidenceSummary) {
        this.course = course;
        this.topicKey = topicKey;
        this.topicLabel = topicLabel;
        this.score = score;
        this.status = status;
        this.assessmentKind = assessmentKind;
        this.evidenceDocumentId = evidenceDocumentId;
        this.evidenceDocumentName = evidenceDocumentName;
        this.evidenceSummary = evidenceSummary;
    }

    @PrePersist @PreUpdate
    void touch() { updatedAt = Instant.now(); }

    public void update(String topicLabel, int score, String status, String assessmentKind,
                       Long evidenceDocumentId, String evidenceDocumentName, String evidenceSummary) {
        this.topicLabel = topicLabel;
        this.score = score;
        this.status = status;
        this.assessmentKind = assessmentKind;
        this.evidenceDocumentId = evidenceDocumentId;
        this.evidenceDocumentName = evidenceDocumentName;
        this.evidenceSummary = evidenceSummary;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Course getCourse() { return course; }
    public String getTopicKey() { return topicKey; }
    public String getTopicLabel() { return topicLabel; }
    public int getScore() { return score; }
    public String getStatus() { return status; }
    public String getAssessmentKind() { return assessmentKind; }
    public Long getEvidenceDocumentId() { return evidenceDocumentId; }
    public String getEvidenceDocumentName() { return evidenceDocumentName; }
    public String getEvidenceSummary() { return evidenceSummary; }
    public Instant getUpdatedAt() { return updatedAt; }
}
