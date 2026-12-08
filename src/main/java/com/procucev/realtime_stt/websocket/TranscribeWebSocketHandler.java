package com.procucev.realtime_stt.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.procucev.realtime_stt.config.GeminiProperties;
import com.procucev.realtime_stt.dto.TranscriptionResponse;
import com.procucev.realtime_stt.service.TranscriptionService;
import com.procucev.realtime_stt.stt.GeminiLiveSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class TranscribeWebSocketHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TranscribeWebSocketHandler.class);

    private final ObjectMapper objectMapper;
    private final GeminiProperties geminiProperties;
    private final TranscriptionService transcriptionService;

    private final Map<String, ActiveSession> sessions = new ConcurrentHashMap<>();

    public TranscribeWebSocketHandler(
            ObjectMapper objectMapper,
            GeminiProperties geminiProperties,
            TranscriptionService transcriptionService) {
        this.objectMapper = objectMapper;
        this.geminiProperties = geminiProperties;
        this.transcriptionService = transcriptionService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), new ActiveSession(session));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        ActiveSession active = sessions.get(session.getId());
        if (active == null) {
            return;
        }
        try {
            JsonNode payload = objectMapper.readTree(message.getPayload());
            String type = payload.path("type").asText("");
            switch (type) {
                case "start" -> startLiveTranscription(active, payload);
                case "stop" -> stopAndPersist(active, payload);
                default -> sendJson(session, Map.of("type", "error", "message", "Unsupported control message: " + type));
            }
        } catch (Exception e) {
            log.warn("Invalid WebSocket control payload", e);
            sendJson(session, Map.of("type", "error", "message", "Invalid control payload"));
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        ActiveSession active = sessions.get(session.getId());
        if (active != null && !active.stopping.get() && active.geminiSession != null) {
            byte[] pcm = new byte[message.getPayload().remaining()];
            message.getPayload().get(pcm);
            active.geminiSession.sendPcmAudio(pcm);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        ActiveSession active = sessions.remove(session.getId());
        if (active != null) {
            active.closeGemini();
        }
    }

    private void startLiveTranscription(ActiveSession active, JsonNode payload) {
        if (!StringUtils.hasText(geminiProperties.getApiKey())) {
            sendJson(active.browserSession, Map.of(
                    "type", "error",
                    "message", "GEMINI_API_KEY is not configured on the server. Set it in your environment and restart."
            ));
            return;
        }

        active.closeGemini();
        active.stopping.set(false);
        active.resetTranscript();
        active.startedAt = Instant.now();
        active.languages = payload.path("languages").asText("Hindi + English");
        active.title = payload.path("title").asText("");

        active.geminiSession = new GeminiLiveSession(
                objectMapper,
                geminiProperties.getWsUrl(),
                geminiProperties.getApiKey(),
                geminiProperties.getModel(),
                active.languages,
                chunk -> {
                    String updated = active.appendChunk(chunk);
                    sendJson(active.browserSession, Map.of(
                            "type", "transcript",
                            "chunk", chunk,
                            "fullText", updated
                    ));
                },
                () -> {
                    String updated = active.markTurnBreak();
                    if (updated != null) {
                        sendJson(active.browserSession, Map.of(
                                "type", "transcript",
                                "chunk", "",
                                "fullText", updated
                        ));
                    }
                },
                () -> sendJson(active.browserSession, Map.of("type", "ready")),
                errorMsg -> sendJson(active.browserSession, Map.of("type", "error", "message", errorMsg))
        );
    }

    private void stopAndPersist(ActiveSession active, JsonNode payload) {
        if (!active.stopping.compareAndSet(false, true)) {
            return;
        }

        String clientText = payload.path("fallbackText").asText("");
        String title = payload.path("title").asText(active.title);
        String languages = payload.path("languages").asText(active.languages);
        int durationSec = active.startedAt != null
                ? (int) Math.max(0, Duration.between(active.startedAt, Instant.now()).getSeconds())
                : 0;

        GeminiLiveSession current = active.geminiSession;
        CompletableFuture<Void> flushFuture = current != null
                ? current.finishAudioStream()
                : CompletableFuture.completedFuture(null);

        flushFuture.whenComplete((ignored, ex) -> {
            active.closeGemini();

            String finalText = active.getTranscriptText().trim();
            if (finalText.isEmpty()) {
                finalText = clientText.trim();
            }

            if (finalText.isEmpty()) {
                sendJson(active.browserSession, Map.of(
                        "type", "stopped",
                        "saved", false,
                        "message", "No speech was detected during this session."
                ));
                return;
            }

            TranscriptionResponse saved = transcriptionService.saveLiveTranscript(
                    title, finalText, languages, durationSec);

            sendJson(active.browserSession, Map.of(
                    "type", "saved",
                    "saved", true,
                    "transcription", saved
            ));
        });
    }

    private void sendJson(WebSocketSession session, Object payload) {
        if (!session.isOpen()) {
            return;
        }
        synchronized (session) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(objectMapper.writeValueAsString(payload)));
                }
            } catch (IOException e) {
                log.debug("Failed sending WebSocket message to client {}", session.getId(), e);
            }
        }
    }

    private static final class ActiveSession {
        private final WebSocketSession browserSession;
        private final StringBuilder transcript = new StringBuilder();
        private final AtomicBoolean stopping = new AtomicBoolean(false);
        private volatile GeminiLiveSession geminiSession;
        private volatile Instant startedAt;
        private volatile String languages = "Hindi + English";
        private volatile String title = "";

        private ActiveSession(WebSocketSession browserSession) {
            this.browserSession = browserSession;
        }

        private void resetTranscript() {
            synchronized (transcript) {
                transcript.setLength(0);
            }
        }

        private String appendChunk(String chunk) {
            synchronized (transcript) {
                transcript.append(chunk);
                return transcript.toString();
            }
        }

        private String markTurnBreak() {
            synchronized (transcript) {
                int len = transcript.length();
                if (len == 0) {
                    return null;
                }
                char last = transcript.charAt(len - 1);
                if (!Character.isWhitespace(last)) {
                    transcript.append(' ');
                    return transcript.toString();
                }
                return null;
            }
        }

        private String getTranscriptText() {
            synchronized (transcript) {
                return transcript.toString();
            }
        }

        private void closeGemini() {
            GeminiLiveSession current = this.geminiSession;
            this.geminiSession = null;
            if (current != null) {
                current.close();
            }
        }
    }
}
