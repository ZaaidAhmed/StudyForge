package ca.yorku.eecs3311.coursepilot.infrastructure.artifact;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnswerArtifactStorageServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void savesUtf8BytesUnderGeneratedCourseScopedNameAndReturnsVerifiedHashAndTimestamp() throws Exception {
        Path root = temporaryDirectory.resolve("answer-artifacts");
        Instant now = Instant.parse("2026-12-19T12:34:56Z");
        var service = new AnswerArtifactStorageService(root, Clock.fixed(now, ZoneOffset.UTC), new ObjectMapper());
        String content = "Round Robin moves a process to the ready queue.\n\u03c0";

        var saved = service.capture(3221L, content);
        Path artifact = root.resolve("3221").resolve(saved.filename());
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        String expectedHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var persisted = new ObjectMapper().readValue(artifact.toFile(), AnswerArtifactStorageService.ArtifactFileRecord.class);

        assertThat(saved.filename()).matches("answer-[0-9a-f-]{36}\\.json");
        assertThat(saved.createdAt()).isEqualTo(now);
        assertThat(saved.content()).isEqualTo(content);
        assertThat(saved.sha256()).isEqualTo(expectedHash);
        assertThat(persisted.courseId()).isEqualTo(3221L);
        assertThat(persisted.createdAt()).isEqualTo(now.toString());
        assertThat(persisted.sha256()).isEqualTo(expectedHash);
        assertThat(persisted.content()).isEqualTo(content);
        assertThat(artifact.toAbsolutePath().normalize()).startsWith(root.toAbsolutePath().normalize());
    }

    @Test
    void separateCourseIdsUseSeparateManagedDirectories() {
        Path root = temporaryDirectory.resolve("answer-artifacts");
        var service = new AnswerArtifactStorageService(root, Clock.systemUTC(), new ObjectMapper());

        var first = service.capture(1L, "first course answer");
        var second = service.capture(2L, "second course answer");

        assertThat(root.resolve("1").resolve(first.filename())).exists();
        assertThat(root.resolve("2").resolve(second.filename())).exists();
        assertThat(first.filename()).isNotEqualTo(second.filename());
    }

    @Test
    void rejectsMissingCourseEmptyContentAndOversizedUtf8Content() {
        var service = new AnswerArtifactStorageService(temporaryDirectory.resolve("answer-artifacts"), Clock.systemUTC(), new ObjectMapper());

        assertThatThrownBy(() -> service.capture(null, "answer"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Select a course");
        assertThatThrownBy(() -> service.capture(1L, "  "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Provide the answer");
        assertThatThrownBy(() -> service.capture(1L, "x".repeat(AnswerArtifactStorageService.MAX_CONTENT_BYTES + 1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("64 KiB");
        assertThat(temporaryDirectory.resolve("answer-artifacts")).doesNotExist();
    }

    @Test
    void reportsStorageFailureWithoutClaimingTheArtifactWasSaved() throws Exception {
        Path blockedRoot = temporaryDirectory.resolve("not-a-directory");
        Files.writeString(blockedRoot, "file blocks directory creation");
        var service = new AnswerArtifactStorageService(blockedRoot, Clock.systemUTC(), new ObjectMapper());

        assertThatThrownBy(() -> service.capture(1L, "answer"))
                .isInstanceOf(AnswerArtifactStorageService.AnswerArtifactStorageException.class)
                .hasMessageContaining("could not be safely saved and verified");
    }
}
