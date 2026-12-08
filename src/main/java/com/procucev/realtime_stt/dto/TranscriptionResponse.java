package com.procucev.realtime_stt.dto;

import com.procucev.realtime_stt.model.Transcription;
import com.procucev.realtime_stt.model.TranscriptionStatus;

import java.time.Instant;

public record TranscriptionResponse(
        Long id,
        String title,
        String content,
        String languages,
        Integer durationSeconds,
        String source,
        TranscriptionStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static TranscriptionResponse from(Transcription entity) {
        return new TranscriptionResponse(
                entity.getId(),
                entity.getTitle(),
                entity.getContent(),
                entity.getLanguages(),
                entity.getDurationSeconds(),
                entity.getSource(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
