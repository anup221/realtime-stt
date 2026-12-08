package com.procucev.realtime_stt.controller;

import com.procucev.realtime_stt.config.GeminiProperties;
import com.procucev.realtime_stt.dto.TranscriptionRequest;
import com.procucev.realtime_stt.dto.TranscriptionResponse;
import com.procucev.realtime_stt.service.TranscriptionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TranscriptionController {

    private final TranscriptionService service;
    private final GeminiProperties geminiProperties;

    public TranscriptionController(TranscriptionService service, GeminiProperties geminiProperties) {
        this.service = service;
        this.geminiProperties = geminiProperties;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        boolean configured = StringUtils.hasText(geminiProperties.getApiKey());
        String model = geminiProperties.getModel() != null ? geminiProperties.getModel() : "";
        return Map.of(
                "status", "UP",
                "geminiConfigured", configured,
                "model", model
        );
    }

    @GetMapping("/transcriptions")
    public List<TranscriptionResponse> list(@RequestParam(value = "q", required = false) String query) {
        return service.listAll(query);
    }

    @GetMapping("/transcriptions/{id}")
    public TranscriptionResponse get(@PathVariable Long id) {
        return service.getOne(id);
    }

    @PostMapping("/transcriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public TranscriptionResponse create(@Valid @RequestBody TranscriptionRequest request) {
        return service.createManual(request);
    }

    @PutMapping("/transcriptions/{id}")
    public TranscriptionResponse update(
            @PathVariable Long id,
            @Valid @RequestBody TranscriptionRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/transcriptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
