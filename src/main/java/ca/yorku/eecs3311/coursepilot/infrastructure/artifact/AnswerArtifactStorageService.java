package ca.yorku.eecs3311.coursepilot.infrastructure.artifact;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class AnswerArtifactStorageService {
    public static final int MAX_CONTENT_BYTES = 64 * 1024;

    private final Path root;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    @Autowired
    public AnswerArtifactStorageService(
            @Value("${coursepilot.storage.answer-artifact-dir:./data/answer-artifacts}") String artifactDir,
            ObjectMapper objectMapper) {
        this(Path.of(artifactDir), Clock.systemUTC(), objectMapper);
    }

    AnswerArtifactStorageService(Path artifactDir, Clock clock, ObjectMapper objectMapper) {
        this.root = artifactDir.toAbsolutePath().normalize();
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    public StoredAnswerArtifact capture(Long courseId, String content) {
        if (courseId == null || courseId <= 0) {
            throw new IllegalArgumentException("Select a course before saving an answer artifact.");
        }
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Provide the answer text to save as an artifact.");
        }

        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length > MAX_CONTENT_BYTES) {
            throw new IllegalArgumentException("Answer artifacts must be 64 KiB or smaller.");
        }

        String filename = "answer-" + UUID.randomUUID() + ".json";
        Path courseDirectory = root.resolve(Long.toString(courseId)).normalize();
        Path target = courseDirectory.resolve(filename).normalize();
        if (!courseDirectory.startsWith(root) || !target.startsWith(courseDirectory)) {
            throw new IllegalArgumentException("The answer-artifact location is unsafe.");
        }

        Instant createdAt = clock.instant();
        try {
            Files.createDirectories(courseDirectory);
            if (Files.isSymbolicLink(root) || Files.isSymbolicLink(courseDirectory)
                    || !courseDirectory.toRealPath(LinkOption.NOFOLLOW_LINKS).startsWith(root.toRealPath())) {
                throw new IOException("The managed answer-artifact directory is unsafe.");
            }
            String digest = sha256(bytes);
            byte[] artifactBytes = objectMapper.writeValueAsBytes(
                    new ArtifactFileRecord(courseId, createdAt.toString(), digest, content));
            Files.write(target, artifactBytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            ArtifactFileRecord readback = objectMapper.readValue(Files.readAllBytes(target), ArtifactFileRecord.class);
            if (!new ArtifactFileRecord(courseId, createdAt.toString(), digest, content).equals(readback)
                    || !digest.equals(sha256(readback.content().getBytes(java.nio.charset.StandardCharsets.UTF_8)))) {
                throw new IOException("The saved answer did not match its readback.");
            }
            return new StoredAnswerArtifact(filename, readback.content(), readback.sha256(), Instant.parse(readback.createdAt()));
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
                // Preserve the original storage failure; a later cleanup can remove a partial artifact.
            }
            throw new AnswerArtifactStorageException("The answer artifact could not be safely saved and verified.", exception);
        }
    }

    public record ArtifactFileRecord(Long courseId, String createdAt, String sha256, String content) { }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available in this runtime.", exception);
        }
    }

    public record StoredAnswerArtifact(String filename, String content, String sha256, Instant createdAt) { }

    public static class AnswerArtifactStorageException extends RuntimeException {
        public AnswerArtifactStorageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
