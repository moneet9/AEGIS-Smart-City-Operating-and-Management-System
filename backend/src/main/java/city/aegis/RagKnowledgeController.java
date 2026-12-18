package city.aegis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/knowledge")
@ConditionalOnProperty(prefix = "aegis.rag", name = "enabled", havingValue = "true")
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai")
@ConditionalOnProperty(name = "spring.ai.model.embedding", havingValue = "openai")
@ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "oracle")
public class RagKnowledgeController {
    private final RagKnowledgeService knowledge;
    private final String ingestApiKey;

    public RagKnowledgeController(RagKnowledgeService knowledge,
                                  @Value("${aegis.rag.ingest-api-key:}") String ingestApiKey) {
        this.knowledge = knowledge;
        this.ingestApiKey = ingestApiKey;
    }

    @PostMapping("/documents")
    public ResponseEntity<?> upsert(@RequestHeader(value = "X-AEGIS-Knowledge-Key", required = false) String key,
                                    @RequestBody RagKnowledgeService.KnowledgeDocument request) {
        ResponseEntity<Map<String, String>> denied = authorize(key);
        if (denied != null) return ResponseEntity.status(denied.getStatusCode()).body(denied.getBody());
        try {
            return ResponseEntity.ok(knowledge.upsert(request));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }

    @GetMapping("/search")
    public ResponseEntity<?> search(@RequestParam String question,
                                    @RequestParam(required = false) String category,
                                    @RequestParam(defaultValue = "6") int topK,
                                    @RequestParam(defaultValue = "0.35") double threshold) {
        try {
            return ResponseEntity.ok(knowledge.retrieve(question, category, topK, threshold));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }

    @DeleteMapping("/documents")
    public ResponseEntity<?> delete(@RequestHeader(value = "X-AEGIS-Knowledge-Key", required = false) String key,
                                    @RequestParam String category,
                                    @RequestParam String source) {
        ResponseEntity<Map<String, String>> denied = authorize(key);
        if (denied != null) return ResponseEntity.status(denied.getStatusCode()).body(denied.getBody());
        try {
            knowledge.deleteSource(category, source);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }

    private ResponseEntity<Map<String, String>> authorize(String suppliedKey) {
        if (ingestApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "RAG_INGEST_API_KEY must be configured before modifying the knowledge base"));
        }
        if (suppliedKey == null || !MessageDigest.isEqual(
                ingestApiKey.getBytes(StandardCharsets.UTF_8), suppliedKey.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "invalid knowledge base key"));
        }
        return null;
    }
}
