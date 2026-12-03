package city.aegis;

import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class RealtimeConfig implements WebSocketConfigurer {
    private final TelemetrySocketHandler handler;
    private final String[] allowedOrigins;

    public RealtimeConfig(TelemetrySocketHandler handler,
            @Value("${aegis.web.allowed-origins:http://localhost:5173,http://127.0.0.1:5173,http://localhost:8443,http://127.0.0.1:8443}") String[] allowedOrigins) {
        this.handler = handler;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/telemetry").setAllowedOrigins(allowedOrigins);
    }
}
