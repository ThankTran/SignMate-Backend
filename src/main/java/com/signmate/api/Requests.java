package com.signmate.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

public final class Requests {

    private Requests() {}

    private static String nfc(String value) {
        return value == null
            ? null
            : java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC);
    }

    public record CurriculumLevel(
        @NotBlank @Pattern(regexp = "Cơ bản|Trung cấp|Nâng cao") String level
    ) {
        public CurriculumLevel {
            level = nfc(level);
        }
    }

    @Deprecated
    public record AuthSync(@Size(max = 1000) String name) {}

    public record CheckAnswer(
        @NotNull @Positive Long lessonId,
        @NotNull @Positive @Max(100) Long questionId,
        @NotBlank @Pattern(regexp = "[A-D]") String selectedOptionId,
        @NotBlank @Size(max = 128) String userSessionId
    ) {}

    // Legacy counts remain accepted for compatibility, but are never trusted when scoring.
    public record FinishLesson(
        @NotNull @Positive Long lessonId,
        @NotBlank @Size(max = 128) String userSessionId,
        @Min(0) Integer correctCount,
        @Min(1) Integer totalQuestions
    ) {}

    public record Privacy(
        @NotBlank @Pattern(regexp = "public|friends|private") String profile,
        @NotBlank @Pattern(regexp = "public|friends|private") String friendList,
        @NotBlank @Pattern(regexp = "public|friends|private") String stats
    ) {}

    public record Profile(
        @NotBlank @Size(max = 100) String name,
        @NotNull @Size(max = 500) String bio,
        @NotBlank @Pattern(regexp = "deaf|hearing") String userType,
        @NotNull @Valid Privacy privacy,
        @Pattern(regexp = "Cơ bản|Trung cấp|Nâng cao") String curriculumLevel
    ) {
        public Profile {
            curriculumLevel = nfc(curriculumLevel);
        }
    }

    public record QuizAnswer(
        @NotNull @Positive Long questionId,
        @NotBlank @Pattern(regexp = "[A-D]") String selectedOptionId
    ) {}

    public record QuizSubmission(
        @NotBlank @Size(max = 128) String userSessionId,
        @NotNull
        @Size(max = 100)
        Map<@Positive Long, @NotBlank @Pattern(regexp = "[A-D]") String> answers
    ) {}

    public record FriendRequest(@NotNull UUID userId) {}

    public record Decision(@NotBlank @Pattern(regexp = "accept|reject") String action) {}

    public record CallInvite(@NotNull UUID partnerId, @NotBlank @Size(max = 150) String topic) {}

    public record Review(@Min(1) @Max(5) int rating, @NotNull @Size(max = 1000) String comment) {}

    public record Report(@NotBlank @Size(max = 1000) String reason) {}

    public record Signal(
        @NotBlank @Pattern(regexp = "offer|answer|ice") String type,
        @NotBlank @Size(max = 32768) String payload
    ) {}

    public record Chat(@NotBlank @Size(max = 2000) String text) {}

    public record Match(@NotNull @Size(min = 1, max = 5) java.util.List<@NotBlank String> topics) {}

    public record Practice(
        @NotBlank @Size(max = 128) String userSessionId,
        @NotBlank @Size(max = 100) String sign
    ) {}
}
