package com.procucev.realtime_stt.config;

import com.procucev.realtime_stt.websocket.TranscribeWebSocketHandler;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private static final int WS_BUFFER_BYTES = 262_144;

    private final TranscribeWebSocketHandler transcribeWebSocketHandler;

    public WebSocketConfig(TranscribeWebSocketHandler transcribeWebSocketHandler) {
        this.transcribeWebSocketHandler = transcribeWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(transcribeWebSocketHandler, "/ws/transcribe")
                .setAllowedOriginPatterns("*");
    }

    @Bean
    public ApplicationListener<WebServerInitializedEvent> webSocketBufferConfigurer(WebApplicationContext context) {
        return event -> {
            ServletContext servletContext = context.getServletContext();
            if (servletContext != null
                    && servletContext.getAttribute("jakarta.websocket.server.ServerContainer") instanceof ServerContainer container) {
                container.setDefaultMaxTextMessageBufferSize(WS_BUFFER_BYTES);
                container.setDefaultMaxBinaryMessageBufferSize(WS_BUFFER_BYTES);
            }
        };
    }
}
