package com.procucev.realtime_stt.service;

import com.procucev.realtime_stt.dto.TranscriptionRequest;
import com.procucev.realtime_stt.dto.TranscriptionResponse;
import com.procucev.realtime_stt.exception.ResourceNotFoundException;
import com.procucev.realtime_stt.model.Transcription;
import com.procucev.realtime_stt.model.TranscriptionStatus;
import com.procucev.realtime_stt.repository.TranscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
public class TranscriptionService {

    private final TranscriptionRepository repository;

    public TranscriptionService(TranscriptionRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<TranscriptionResponse> listAll(String query) {
        List<Transcription> items = StringUtils.hasText(query)
                ? repository.search(query.trim())
                : repository.findAllByOrderByCreatedAtDesc();
        return items.stream().map(TranscriptionResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public TranscriptionResponse getOne(Long id) {
        return TranscriptionResponse.from(loadOrThrow(id));
    }

    @Transactional
    public TranscriptionResponse createManual(TranscriptionRequest req) {
        Transcription entity = buildEntity(
                req.title(),
                req.content(),
                req.languages(),
                req.durationSeconds() != null ? req.durationSeconds() : 0,
                "MANUAL"
        );
        return TranscriptionResponse.from(repository.save(entity));
    }

    @Transactional
    public TranscriptionResponse saveLiveTranscript(String title, String content, String languages, int durationSeconds) {
        Transcription entity = buildEntity(title, content, languages, durationSeconds, "LIVE_MIC");
        return TranscriptionResponse.from(repository.save(entity));
    }

    @Transactional
    public TranscriptionResponse update(Long id, TranscriptionRequest req) {
        Transcription entity = loadOrThrow(id);
        entity.setTitle(deriveTitle(req.title(), req.content()));
        entity.setContent(req.content().trim());
        if (StringUtils.hasText(req.languages())) {
            entity.setLanguages(req.languages().trim());
        }
        if (req.durationSeconds() != null) {
            entity.setDurationSeconds(req.durationSeconds());
        }
        return TranscriptionResponse.from(repository.save(entity));
    }

    @Transactional
    public void delete(Long id) {
        Transcription entity = loadOrThrow(id);
        repository.delete(entity);
    }

    private Transcription buildEntity(String title, String content, String languages, int durationSeconds, String source) {
        Transcription entity = new Transcription();
        entity.setTitle(deriveTitle(title, content));
        entity.setContent(content.trim());
        entity.setLanguages(StringUtils.hasText(languages) ? languages.trim() : "Hindi + English");
        entity.setDurationSeconds(Math.max(0, durationSeconds));
        entity.setSource(source);
        entity.setStatus(TranscriptionStatus.COMPLETED);
        return entity;
    }

    private Transcription loadOrThrow(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException(id));
    }

    private String deriveTitle(String rawTitle, String content) {
        if (StringUtils.hasText(rawTitle)) {
            return rawTitle.trim();
        }
        String normalized = content == null ? "" : content.trim().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            return "Untitled Session";
        }
        return normalized.length() <= 60 ? normalized : normalized.substring(0, 57) + "...";
    }
}
