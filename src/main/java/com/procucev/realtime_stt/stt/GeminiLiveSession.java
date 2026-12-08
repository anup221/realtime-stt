package com.procucev.realtime_stt.stt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class GeminiLiveSession implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GeminiLiveSession.class);
    private static final HttpClient SHARED_HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final ObjectMapper objectMapper;
    private final String model;
    private final String languageHint;
    private final Consumer<String> onTranscriptChunk;
    private final Runnable onTurnComplete;
    private final Runnable onSetupReady;
    private final Consumer<String> onError;

    private final AtomicBoolean setupComplete = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Queue<byte[]> pendingAudio = new ConcurrentLinkedQueue<>();
    private final CompletableFuture<Void> flushCompletion = new CompletableFuture<>();

    private volatile WebSocket upstreamSocket;

    public GeminiLiveSession(
            ObjectMapper objectMapper,
            String wsUrl,
            String apiKey,
            String model,
            String languageHint,
            Consumer<String> onTranscriptChunk,
            Runnable onTurnComplete,
            Runnable onSetupReady,
            Consumer<String> onError) {
        this.objectMapper = objectMapper;
        this.model = model;
        this.languageHint = languageHint;
        this.onTranscriptChunk = onTranscriptChunk;
        this.onTurnComplete = onTurnComplete;
        this.onSetupReady = onSetupReady;
        this.onError = onError;

        String separator = wsUrl.contains("?") ? "&" : "?";
        URI uri = URI.create(wsUrl + separator + "key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8));

        SHARED_HTTP_CLIENT.newWebSocketBuilder()
                .buildAsync(uri, new UpstreamListener())
                .whenComplete((ws, throwable) -> {
                    if (throwable != null) {
                        log.error("Failed to connect to Gemini Live API", throwable);
                        flushCompletion.complete(null);
                        if (!closed.get()) {
                            onError.accept("Could not connect to Gemini Live API: " + throwable.getMessage());
                        }
                    } else {
                        this.upstreamSocket = ws;
                    }
                });
    }

    public void sendPcmAudio(byte[] pcmBytes) {
        if (closed.get() || pcmBytes == null || pcmBytes.length == 0) {
            return;
        }
        if (!setupComplete.get() || upstreamSocket == null) {
            if (pendingAudio.size() < 250) {
                pendingAudio.offer(pcmBytes);
            }
            return;
        }
        sendMediaChunk(pcmBytes);
    }

    public CompletableFuture<Void> finishAudioStream() {
        WebSocket ws = this.upstreamSocket;
        if (ws == null || closed.get() || !setupComplete.get()) {
            flushCompletion.complete(null);
            return flushCompletion;
        }
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.putObject("realtimeInput").put("audioStreamEnd", true);
            ws.sendText(objectMapper.writeValueAsString(root), true);
        } catch (Exception e) {
            log.debug("Failed sending audioStreamEnd to Gemini", e);
            flushCompletion.complete(null);
            return flushCompletion;
        }
        return flushCompletion.orTimeout(750, TimeUnit.MILLISECONDS)
                .exceptionally(ex -> null);
    }

    private void flushPendingAudio() {
        byte[] chunk;
        while ((chunk = pendingAudio.poll()) != null) {
            sendMediaChunk(chunk);
        }
    }

    private void sendMediaChunk(byte[] pcmBytes) {
        WebSocket ws = this.upstreamSocket;
        if (ws == null || closed.get()) {
            return;
        }
        try {
            ObjectNode root = objectMapper.createObjectNode();
            ObjectNode realtimeInput = root.putObject("realtimeInput");
            ArrayNode mediaChunks = realtimeInput.putArray("mediaChunks");
            ObjectNode media = mediaChunks.addObject();
            media.put("mimeType", "audio/pcm;rate=16000");
            media.put("data", Base64.getEncoder().encodeToString(pcmBytes));

            ws.sendText(objectMapper.writeValueAsString(root), true);
        } catch (Exception e) {
            log.warn("Failed to send PCM audio chunk to Gemini", e);
        }
    }

    private void sendInitialSetup(WebSocket ws) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            ObjectNode setup = root.putObject("setup");
            setup.put("model", model);

            ObjectNode generationConfig = setup.putObject("generationConfig");
            generationConfig.putArray("responseModalities").add("AUDIO");

            String instruction = "You are a silent real-time multilingual speech transcriber. "
                    + "The user speaks in " + languageHint + " (including Hindi-English Hinglish code-switching). "
                    + "Do not converse, summarize, or interrupt; simply listen to the user's speech.";
            ObjectNode systemInstruction = setup.putObject("systemInstruction");
            systemInstruction.putArray("parts").addObject().put("text", instruction);

            setup.putObject("inputAudioTranscription");

            ws.sendText(objectMapper.writeValueAsString(root), true);
        } catch (Exception e) {
            log.error("Failed to build Gemini setup payload", e);
            onError.accept("Failed to initialize Gemini Live setup: " + e.getMessage());
        }
    }

    private void handleServerPayload(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);

            if (root.has("error")) {
                String msg = root.path("error").path("message").asText("Unknown Gemini API error");
                log.error("Gemini Live error frame: {}", rawJson);
                flushCompletion.complete(null);
                onError.accept("Gemini Live error: " + msg);
                return;
            }

            if (root.has("setupComplete")) {
                setupComplete.set(true);
                flushPendingAudio();
                onSetupReady.run();
                return;
            }

            JsonNode serverContent = root.path("serverContent");
            if (!serverContent.isMissingNode()) {
                JsonNode inputTranscription = serverContent.path("inputTranscription");
                if (!inputTranscription.isMissingNode()) {
                    String text = inputTranscription.path("text").asText("");
                    if (!text.isEmpty()) {
                        onTranscriptChunk.accept(text);
                    }
                }
                if (serverContent.path("turnComplete").asBoolean(false)) {
                    onTurnComplete.run();
                    flushCompletion.complete(null);
                }
            }
        } catch (Exception e) {
            log.warn("Unable to parse Gemini Live message: {}", rawJson, e);
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            pendingAudio.clear();
            flushCompletion.complete(null);
            WebSocket ws = this.upstreamSocket;
            if (ws != null) {
                try {
                    ws.sendClose(WebSocket.NORMAL_CLOSURE, "Session ended");
                } catch (Exception e) {
                    log.debug("Error closing Gemini upstream WebSocket", e);
                }
            }
        }
    }

    private final class UpstreamListener implements WebSocket.Listener {
        private final StringBuilder textBuffer = new StringBuilder();
        private final ByteArrayOutputStream binaryBuffer = new ByteArrayOutputStream();

        @Override
        public void onOpen(WebSocket webSocket) {
            upstreamSocket = webSocket;
            sendInitialSetup(webSocket);
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String complete = textBuffer.toString();
                textBuffer.setLength(0);
                handleServerPayload(complete);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            binaryBuffer.writeBytes(bytes);
            if (last) {
                String complete = binaryBuffer.toString(StandardCharsets.UTF_8);
                binaryBuffer.reset();
                handleServerPayload(complete);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            log.info("Gemini Live WebSocket closed: {} {}", statusCode, reason);
            flushCompletion.complete(null);
            if (!closed.get() && statusCode != WebSocket.NORMAL_CLOSURE) {
                onError.accept("Gemini Live connection closed (" + statusCode + "): " + reason);
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            log.error("Gemini Live WebSocket error", error);
            flushCompletion.complete(null);
            if (!closed.get()) {
                onError.accept("Gemini Live stream error: " + error.getMessage());
            }
        }
    }
}
