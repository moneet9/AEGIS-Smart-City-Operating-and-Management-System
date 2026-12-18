package city.aegis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Local-model document ingestion and metadata-aware vector retrieval. */
@Service
@ConditionalOnProperty(prefix = "aegis.rag", name = "enabled", havingValue = "true")
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai")
@ConditionalOnProperty(name = "spring.ai.model.embedding", havingValue = "openai")
@ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "oracle")
public class RagKnowledgeService {
    private static final int MAX_CONTENT_CHARS = 250_000;
    private static final int CHUNK_CHARS = 2_200;
    private static final int CHUNK_OVERLAP = 280;
    private static final Pattern CATEGORY = Pattern.compile("[a-zA-Z0-9_-]{1,48}");
    private static final Set<String> STOPWORDS = Set.of(
        "the", "and", "for", "with", "from", "that", "this", "are", "was", "were", "will", "can", "does", "has", "have"
    );
    private final VectorStore vectorStore;

    public RagKnowledgeService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public IngestionResult upsert(KnowledgeDocument input) {
        validate(input);
        String category = input.category().toLowerCase(java.util.Locale.ROOT);
        String sourceId = sourceId(category, input.source());
        String version = UUID.randomUUID().toString();
        List<String> chunks = chunk(input.content().strip());
        List<Document> documents = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("sourceId", sourceId);
            metadata.put("source", input.source());
            metadata.put("title", input.title());
            metadata.put("category", category);
            metadata.put("chunk", i + 1);
            metadata.put("chunks", chunks.size());
            metadata.put("version", version);
            metadata.put("ingestedAt", Instant.now().toString());
            documents.add(new Document(chunks.get(i), metadata));
        }
        vectorStore.add(documents);
        // Index the replacement first so a temporary embedding-server failure cannot erase the current document.
        vectorStore.delete("sourceId == '" + sourceId + "' && version != '" + version + "'");
        return new IngestionResult(sourceId, input.title(), input.source(), category, documents.size());
    }

    public List<RetrievedChunk> retrieve(String question, String category, int topK, double threshold) {
        if (question == null || question.isBlank()) throw new IllegalArgumentException("question is required");
        if (topK < 1 || topK > 8) throw new IllegalArgumentException("topK must be between 1 and 8");
        if (threshold < 0 || threshold > 1) throw new IllegalArgumentException("threshold must be between 0 and 1");
        var search = SearchRequest.builder()
            .query(question)
            .topK(Math.min(24, Math.max(12, topK * 3)))
            .similarityThreshold(threshold);
        if (category != null && !category.isBlank()) {
            if (!CATEGORY.matcher(category).matches()) throw new IllegalArgumentException("category may contain only letters, numbers, _ and -");
            search.filterExpression("category == '" + category.toLowerCase(java.util.Locale.ROOT) + "'");
        }
        List<Document> candidates = vectorStore.similaritySearch(search.build());
        Set<String> queryTerms = terms(question);
        List<Document> reranked = java.util.stream.IntStream.range(0, candidates.size()).boxed()
            .sorted(Comparator.<Integer>comparingDouble(rank -> {
                Document document = candidates.get(rank);
                Set<String> documentTerms = terms(document.getText());
                long overlap = queryTerms.stream().filter(documentTerms::contains).count();
                int lexicalRank = overlap == 0 ? candidates.size() + 1
                    : 1 + (int) candidates.stream().filter(other -> terms(other.getText()).stream()
                        .filter(queryTerms::contains).count() > overlap).count();
                return 0.7 / (60 + rank + 1) + 0.3 / (60 + lexicalRank);
            }).reversed())
            .limit(topK).map(candidates::get).toList();
        return reranked.stream().map(document -> {
            Map<String, Object> metadata = document.getMetadata();
            return new RetrievedChunk(
                string(metadata, "title"), string(metadata, "source"), string(metadata, "category"),
                number(metadata, "chunk"), number(metadata, "chunks"), document.getText()
            );
        }).toList();
    }

    public void deleteSource(String category, String source) {
        if (category == null || !CATEGORY.matcher(category).matches()) throw new IllegalArgumentException("valid category is required");
        if (source == null || source.isBlank()) throw new IllegalArgumentException("source is required");
        vectorStore.delete("sourceId == '" + sourceId(category.toLowerCase(java.util.Locale.ROOT), source) + "'");
    }

    private static void validate(KnowledgeDocument input) {
        if (input == null || blank(input.title()) || blank(input.source()) || blank(input.category()) || blank(input.content()))
            throw new IllegalArgumentException("title, source, category and content are required");
        if (input.title().length() > 200 || input.source().length() > 200 || !CATEGORY.matcher(input.category()).matches())
            throw new IllegalArgumentException("title/source is too long or category is invalid");
        if (input.content().length() > MAX_CONTENT_CHARS) throw new IllegalArgumentException("content exceeds 250000 characters");
    }

    /** Paragraph-aware character windows with overlap keep semantic neighbors together and retain boundary context. */
    private static List<String> chunk(String content) {
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n').replaceAll("[\\t ]+", " ");
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(start + CHUNK_CHARS, normalized.length());
            if (end < normalized.length()) {
                int boundary = Math.max(normalized.lastIndexOf("\n\n", end), normalized.lastIndexOf(". ", end));
                if (boundary > start + CHUNK_CHARS / 2) end = boundary + (normalized.startsWith("\n\n", boundary) ? 2 : 1);
            }
            String value = normalized.substring(start, end).strip();
            if (!value.isEmpty()) chunks.add(value);
            if (end >= normalized.length()) break;
            start = Math.max(start + 1, end - CHUNK_OVERLAP);
        }
        return List.copyOf(chunks);
    }

    private static Set<String> terms(String text) {
        Set<String> result = new HashSet<>();
        for (String token : text.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}_-]+")) {
            if (token.length() > 2 && !STOPWORDS.contains(token)) {
                result.add(token);
            }
        }
        return result;
    }

    private static String sourceId(String category, String source) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((category + "\n" + source.strip()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static String string(Map<String, Object> metadata, String key) { return String.valueOf(metadata.getOrDefault(key, "")); }
    private static int number(Map<String, Object> metadata, String key) {
        Object value = metadata.get(key);
        return value instanceof Number n ? n.intValue() : 0;
    }

    public record KnowledgeDocument(String title, String source, String category, String content) {}
    public record IngestionResult(String sourceId, String title, String source, String category, int chunksIndexed) {}
    public record RetrievedChunk(String title, String source, String category, int chunk, int chunks, String text) {}
}
