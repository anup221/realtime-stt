package com.procucev.realtime_stt.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TranscriptionRequest(
        @Size(max = 200, message = "Title must be at most 200 characters")
        String title,

        @NotBlank(message = "Transcription content cannot be blank")
        String content,

        @Size(max = 80, message = "Languages must be at most 80 characters")
        String languages,

        @Min(value = 0, message = "Duration cannot be negative")
        Integer durationSeconds
) {
}
