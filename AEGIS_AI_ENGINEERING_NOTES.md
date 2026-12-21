# AEGIS AI engineering notes

## 1. What the project actually uses

AEGIS combines synthetic sensor generation, statistical forecasting, bounded feedback control and optional LLM inference. The backend does not train a neural network. Each technique has a different responsibility.

| Technique | Implementation | Purpose |
| --- | --- | --- |
| Seasonal autoregression | ConcurrentSensorPublisher | Generate correlated synthetic readings with daily and annual variation |
| Markov state transitions | ConcurrentSensorPublisher | Generate persistent normal, warning and critical states |
| Linear regression | TelemetryForecastService | Forecast one asset from historical readings |
| Short linear trend and feedback control | SimulationControlController and SimulationControlService | Adjust synthetic department targets in adaptive mode |
| LLM inference | SimulationSuggestionController and AiInsightService | Suggest a target or explain supplied city data |
| Retrieval-augmented generation (RAG) | RagKnowledgeService | Optionally retrieve reference passages for explanations |

These components are independent. The simulator works without an LLM. The adaptive controller uses database readings and deterministic calculations. The optional LLM does not train the regression or automatically execute its suggestions.

## 2. Sensor generation

Source: backend/sensor-simulator/src/main/java/city/aegis/simulator/ConcurrentSensorPublisher.java

Each department has a profile containing a baseline, daily amplitude, annual amplitude, noise, minimum, maximum and persistence. Each asset has a previous value and a state. The simulator generates a seasonal mean using sinusoidal daily and annual terms, adds an asset-specific calibration, incorporates the previous value, adds a state-dependent shift and random innovation, and clamps the result to the profile bounds.

Conceptually:

~~~text
seasonal mean = baseline + daily term + annual term
next value = seasonal mean + calibration
           + persistence * (previous value - seasonal mean)
           + state shift + noise
value = clamp(next value, profile minimum, profile maximum)
~~~

The implementation uses a fixed transition rule for the three states. A normal state usually remains normal. Warning and critical states have different transition probabilities. The probabilities are designed simulation parameters, and have not been learned from real sensor data.

**Why this choice?** Independent random numbers create jitter with no temporal structure. Persistence makes nearby readings related. Seasonal terms provide predictable variation. Markov states create runs of unusual readings. Bounds keep synthetic values within the chosen profile range.

**Alternatives:** A physical hydraulic or electrical model can better represent real equipment when calibrated, but requires domain equations and parameters. A trained sequence model can learn patterns from historical data, but needs representative training and evaluation data. The current generator is transparent and inexpensive.

**Improvement:** Add reproducible random seeds, calibrated profiles and scenario tests. Compare synthetic distributions and autocorrelation with representative real data before claiming realism.

## 3. Operator targets and the feedback loop

Sources:
- backend/src/main/java/city/aegis/SimulationControlService.java
- backend/src/main/java/city/aegis/SimulationControlController.java
- backend/src/main/java/city/aegis/SimulationBaselines.java
- src/ConnectedCity.tsx

Targets are percentages from 0 to 100, stored in API memory for 16 department codes. Manual mode preserves the operator target. The simulator fetches targets before each batch and scales generated readings. The per-asset scale moves toward the requested fraction over successive generated samples. A zero target sets the next generated sample to zero immediately.

For example, setting street lighting to zero affects subsequent synthetic SL readings. Previously stored readings remain unchanged. A batch may cover only part of the assets, so the whole department does not update simultaneously.

~~~text
Operator selects department and target
    -> PUT simulation target
    -> simulator reads targets before next batch
    -> generator scales synthetic value
    -> Spring Boot persists event in Oracle
    -> Kafka publishes event
    -> WebSocket delivers event to city view
~~~

**Why this choice?** A common target API keeps the simulator and operator view consistent. The existing ingestion path remains the source of persisted readings. A gradual scale change gives a visible response over time. For weather, noise and similar departments this is a synthetic scenario multiplier. It does not represent a physical actuator.

**Limitations:** Targets reset when the API restarts. A target is currently department-wide. The generator scales values in their native units, so zero may have no meaningful physical interpretation for some metrics such as temperature. The simulated status is not a full physical equipment-state model.

## 4. Adaptive AI mode

The controller requests up to eight recent values for a department, ordered newest first. It fits a short linear trend using sample positions, predicts the next position and converts the forecast into a percentage of the reference baseline. The service compares that percentage with a fixed 75-percent reference and adjusts the target by at most three percentage points per optimization call. Manual targets are left unchanged.

~~~text
error = 75 - predicted percentage
adjustment = clamp(error * 0.15, -3, 3)
new target = clamp(old target + adjustment, 0, 100)
~~~

The simulator triggers optimization for departments in AI mode before generating the next batch. This is a bounded statistical feedback controller. It does not learn a policy or train model parameters from experience.

**Why this choice?** A simple controller is understandable, cheap and easy to test. Bounds limit abrupt changes in this demonstration. An LLM is unnecessary for every sensor cycle.

**Alternatives:** A fixed target is predictable but cannot respond to changing readings. A PID controller could account for accumulated and changing error. Model predictive control can optimize multiple constraints if a useful plant model exists. Reinforcement learning would require a defined reward, simulation environment and careful evaluation.

**Important limitation:** The reference is the same normalized percentage for all departments. Samples can come from different assets and are treated as evenly spaced positions. This is a demonstration policy. Improve it with per-department objectives, per-asset time-aware estimates and tests for overshoot, oscillation and stale data.

## 5. Historical forecasting

Source: backend/src/main/java/city/aegis/TelemetryForecastService.java

The forecast endpoint is GET /api/assets/{id}/forecast?horizon=12. The service retrieves up to 500 structured historical readings, filters to the latest unit and requires at least eight compatible points. It fits a straight line using least squares, with elapsed hours as the input. The slope represents change per hour. A median positive sampling interval determines future timestamps. The horizon is bounded from 1 to 48 points.

The response includes estimated values and approximate 95-percent prediction intervals derived from historical residuals. These intervals rely on statistical assumptions and may be poorly calibrated for seasonal, correlated or changing sensor data.

**Why linear regression?** It is inexpensive, interpretable and useful as a baseline. A slope and residual error are easy to inspect. It does not capture every nonlinear or seasonal pattern.

**Alternatives:** Exponential smoothing can model level and trend. Seasonal time-series methods can represent recurring cycles. More complex learned models require enough representative data and evaluation.

**Improvement:** Use time-based holdout evaluation, compare against a last-value baseline, report MAE and interval coverage, and handle irregular sampling and outliers explicitly.

## 6. Spring AI integration

Sources:
- backend/build.gradle
- backend/src/main/java/city/aegis/AiInsightService.java
- backend/src/main/java/city/aegis/SimulationSuggestionController.java
- backend/src/main/java/city/aegis/RagKnowledgeService.java
- backend/src/main/resources/application.properties

Spring AI supplies the OpenAI-compatible model integration and ChatClient abstraction. The project imports the Spring AI 1.1.8 BOM and includes the OpenAI model starter and Oracle vector-store starter. Spring creates a ChatClient.Builder when the model integration is enabled and configured. The application builds a client and calls prompt(), supplies system and user context, then calls the model and reads the response content.

The suggestion endpoint POST /api/simulation/suggestions/{code} supplies the current target, reference baseline and recent readings for a recently observed asset. It requests JSON containing percent and reason. The backend parses the response and checks the percentage range. The operator must separately apply the suggestion. A model response can fail parsing or be unavailable, in which case the endpoint returns an unavailable response.

AiInsightService builds context from an asset or city snapshot, optionally adds a numeric forecast and retrieved reference passages, and asks the model for an explanation. It distinguishes forecast values from observed readings in its prompt. Model output can still be incorrect and needs review.

**Why Spring AI?** It integrates model clients with Spring dependency injection and configuration. It keeps provider calls out of the business controller and supports chat, embeddings and vector-store workflows. A direct HTTP client offers more control over transport details but requires more integration code.

**Why an OpenAI-compatible interface?** LM Studio exposes compatible endpoints for local inference. The provider name describes the API protocol used by Spring AI. A locally configured endpoint can serve the requests on the local machine. Confirm the configured address before sending data.

## 7. LM Studio setup

1. Install LM Studio and load a suitable instruction/chat model.
2. Start its local server, normally on port 1234.
3. Copy the exact loaded model identifier.
4. Configure the repository's .env for Docker Compose using the example below.
5. Restart the API container after changing configuration.

~~~dotenv
AI_ENABLED=true
AI_MODEL_PROVIDER=openai
AI_BASE_URL=http://host.docker.internal:1234
AI_CHAT_MODEL=your-loaded-chat-model-id
AI_EMBEDDING_PROVIDER=none
AI_VECTORSTORE_PROVIDER=none
RAG_ENABLED=false
~~~

For a backend running directly on the host, use http://localhost:1234 as the Spring AI base URL. Inside a container, localhost refers to that container. Docker Desktop provides host.docker.internal for reaching the host.

The Spring AI 1.x OpenAI integration normally appends /v1/chat/completions to the base URL. Use the host and port for AI_BASE_URL unless you explicitly configure a different completions path. The repository defaults currently include /v1, which may duplicate the path. Set the explicit environment value above and verify the requested URL. The LM Studio OpenAI-compatible API itself exposes /v1/chat/completions.

Official references:
- Spring AI 1.x base URL discussion and path explanation https://github.com/spring-projects/spring-ai/issues/2255
- LM Studio compatible endpoints https://lmstudio.ai/docs/developer/openai-compat

The configured API-key field can use the local placeholder expected by the integration when the local server does not require a key. Never put real provider credentials into source control. A loaded model, compatible response format and reachable server are required. The exact model is chosen by the operator and has not been benchmarked in this project.

## 8. Optional RAG

RAG retrieves relevant reference text and includes it in a model prompt. An embedding model converts text into vectors. Oracle's vector store stores and searches those vectors using configured similarity settings. The project configures cosine distance and the AEGIS_KNOWLEDGE_VECTORS table.

The retrieval path is optional. It requires an embedding provider and model, vector-store configuration and ingested reference documents. The chat model and embedding model serve different roles. Use compatible embeddings for ingestion and retrieval. If the embedding model changes, plan to re-embed the corpus.

**Why RAG?** It gives the model relevant operational reference material without retraining it. Retrieved passages can be cited in the response. Retrieval can miss relevant material, and generated claims still need verification.

**Alternatives:** Plain prompting is simpler for small, current snapshots. Keyword search can be effective for exact identifiers. Fine-tuning changes model behavior but does not automatically keep facts current. Evaluate retrieval quality and answer grounding before relying on it.

## 9. Data flow and failure behavior

~~~text
Synthetic profiles -> generated reading -> Spring MVC
  -> Oracle transaction -> Kafka -> WebSocket -> dashboard

Oracle history -> numeric forecast -> adaptive target
  -> next simulator batch

Recent readings + target -> Spring AI ChatClient -> LM Studio
  -> validated suggestion -> operator may apply
~~~

Oracle and Kafka are separate steps. Publication is asynchronous and can fail after persistence. A transactional outbox would improve delivery reliability. The dashboard can fetch a persisted snapshot after reconnecting. The optional LLM can be unavailable while manual controls and statistical feedback continue operating.

## 10. Interview explanation

We use a seasonal autoregressive simulator with Markov state transitions to produce varied synthetic readings. We use linear regression as an interpretable forecast baseline. Adaptive mode combines a short trend estimate with bounded feedback. Spring AI connects the Java application to a locally hosted language model through its OpenAI-compatible API. The LLM provides advisory explanations and target suggestions. Optional RAG supplies reference passages. These choices keep the deterministic control loop separate from model-generated text.

## 11. Verification and next steps

Java compilation, controller unit tests and frontend builds passed during implementation. Full Docker startup and LM Studio inference were not verified end to end. Test manual zero, target changes, adaptive convergence, model timeout and malformed JSON with the running stack. Measure forecast error on held-out data. Add durable target storage, a publication outbox and repeatable simulation scenarios before making production reliability claims.

# Detailed model selection and Spring AI walkthrough

## 12. Which model is actually selected?

There is no fixed named LLM such as Llama, Qwen or Mistral committed as the model for every deployment. The backend reads AI_CHAT_MODEL and AI_EMBEDDING_MODEL. The application defaults are the placeholders local-chat-model and local-embedding-model. No .env model selection was available during this review. The model actually served depends on the operator's LM Studio installation and environment.

| Component | Current implementation | Model identity |
| --- | --- | --- |
| Sensor generator | Seasonal autoregressive process with a fixed Markov state model | Java code and per-department parameters |
| Asset forecast | Ordinary least-squares linear regression | Fitted from the asset's recent readings on request |
| Adaptive controller | Short linear trend plus bounded feedback | Deterministic calculation over recent department samples |
| Chat | Spring AI OpenAI-compatible chat client | AI_CHAT_MODEL, selected at deployment |
| Embeddings | Optional Spring AI embedding provider | AI_EMBEDDING_MODEL, selected at deployment |
| Retrieval | Oracle vector store plus lexical reranking | Uses the selected embedding model and document corpus |

An LLM model ID, quantization, context window, hardware requirement and measured response quality cannot be inferred from a placeholder. Record the exact model identifier shown by LM Studio when evaluating a deployment. A model loaded in LM Studio is pretrained. AEGIS sends inference requests and does not fine-tune it.

## 13. Choosing an LLM for this workload

A suitable candidate is an instruction-tuned model that follows short structured-output instructions and can summarize numeric context without inventing causes. Evaluate a small model that fits available memory alongside a larger candidate if hardware permits. Llama, Qwen and Mistral families are possible candidates for evaluation. None is established as the project's selected model.

For the suggestion endpoint, evaluate whether the response is valid JSON, whether percent remains between 0 and 100, whether the reason matches the supplied readings, and how long inference takes. For explanations, check factual agreement with the supplied context and whether missing evidence is acknowledged. Use the same questions, readings, prompt and generation settings for each candidate.

**Why keep the LLM optional?** Numerical feedback runs frequently and should have predictable latency. Text explanation and an occasional suggestion can tolerate model inference time. The city remains usable if the model server is down.

**Trade-off:** Smaller or more heavily quantized models may use less memory, but can struggle with instruction following or numerical reasoning. Larger models may improve some responses at a higher cost. Select using measured results on the target machine.

## 14. Spring AI dependency and configuration path

The backend Gradle build imports the Spring AI 1.1.8 BOM and includes spring-ai-starter-model-openai and spring-ai-starter-vector-store-oracle. The BOM aligns compatible dependency versions. Spring Boot auto-configuration creates model and client beans when the corresponding properties are enabled.

The application properties map environment values into Spring AI settings:

~~~properties
aegis.ai.enabled=${AI_ENABLED:false}
spring.ai.model.chat=${AI_MODEL_PROVIDER:none}
spring.ai.model.embedding=${AI_EMBEDDING_PROVIDER:none}
spring.ai.vectorstore.type=${AI_VECTORSTORE_PROVIDER:none}
spring.ai.openai.base-url=${AI_BASE_URL:http://localhost:1234/v1}
spring.ai.openai.chat.options.model=${AI_CHAT_MODEL:local-chat-model}
spring.ai.openai.embedding.options.model=${AI_EMBEDDING_MODEL:local-embedding-model}
~~~

The URL shown above is the repository's current default. For Spring AI 1.x, the default chat completions path includes /v1. Set AI_BASE_URL to the server origin such as http://host.docker.internal:1234 for Docker, or explicitly adjust the completion path if using a different server layout. Verify the actual requested path when testing. The LM Studio compatible API exposes /v1/chat/completions.

The Compose service passes these values to the API container. The Docker host address is needed because localhost inside the container refers to the container itself. When running Java directly on the host, use localhost:1234.

## 15. Methods used for LLM suggestions

Source: SimulationSuggestionController.java

1. Spring injects ChatClient.Builder. The constructor calls build() to create the client.
2. The controller obtains the department target and queries recent telemetry. It chooses the most recently observed asset in that department and retrieves up to 20 readings for it.
3. chat.prompt() starts a request specification.
4. system(...) supplies the task instructions and expected JSON fields.
5. user(...) supplies the department code, current target, baseline and history.
6. call() performs a synchronous model request.
7. content() extracts the textual response.
8. ObjectMapper.readValue(...) parses the response into the Suggestion record. Application code checks the percentage and reason.
9. The controller returns a suggestion to the operator. A separate action applies it as a manual target.

~~~java
String result = chat.prompt()
    .system("For a fictional sensor simulation, suggest an output percentage from 0 to 100.")
    .user(context)
    .call()
    .content();
~~~

This simplified snippet illustrates the fluent API. The source contains the full prompt and validation. The application parses JSON text itself. It does not currently use Spring AI's entity conversion or a model-enforced JSON schema for this endpoint.

**Why ChatClient?** The fluent interface keeps prompt construction near the business operation and lets the Spring container provide the configured model. Direct HTTP would require constructing requests and decoding provider responses manually. The synchronous call is straightforward for occasional suggestions, but a slow model occupies the request thread. Add explicit timeouts and consider asynchronous jobs if inference becomes frequent.

**Failure behavior:** Unknown departments return not found. Model or parsing failures return an unavailable response. A syntactically valid suggestion can still be inappropriate. Bounds checking establishes the numeric range only.

## 16. Methods used for operational explanations

Source: AiInsightService.java

The service uses the same ChatClient pattern. For a selected asset it builds context from the asset snapshot and tries TelemetryForecastService.forecast(). For a city-wide question it summarizes status counts, open alerts and a limited set of low-health assets. If RAG is available, retrieve() supplies reference passages. The service labels those passages with numbered references and adds them to the prompt.

The system message tells the model to distinguish observations from forecasts and state when evidence is missing. The answer is returned with forecast data and source metadata. These prompt instructions guide generation and do not guarantee factual correctness.

**Why calculate forecasts in Java?** A language model can describe a trend, but the numeric forecast should be computed from the data with a reproducible method. This design lets the LLM explain the result while keeping the calculation testable.

**Available Spring AI features and current usage** ChatClient prompt construction and synchronous calls are used. VectorStore and SearchRequest are used for optional retrieval. Streaming responses, tool calling, structured output converters and autonomous agents are possible extensions. They are not implemented in this suggestion flow.

## 17. RAG implementation in detail

Source: RagKnowledgeService.java

Ingestion validates document fields and splits content into approximately 2,200-character windows with 280-character overlap. It prefers paragraph or sentence boundaries when available. Each Document contains text and metadata such as source, category, chunk number and version. VectorStore.add(documents) invokes the configured embedding integration and stores vectors.

The replacement is indexed before older versions are deleted. This avoids removing the previous version before a successful insertion, though a failure during cleanup can leave multiple versions temporarily present.

Retrieval uses SearchRequest.builder(), query(), topK(), similarityThreshold() and an optional filterExpression(). vectorStore.similaritySearch() returns candidates. The service combines their vector-search rank with a lexical rank based on overlapping terms, then returns the highest-ranked chunks. The implementation uses rank-based fusion with weights 0.7 and 0.3 and a rank constant of 60.

**Why use overlap?** A paragraph can cross a chunk boundary. Repeating a small amount of context reduces the chance of losing a sentence's meaning. Larger overlap increases embedding and storage cost.

**Why combine retrieval signals?** Semantic similarity can find related wording. Exact identifiers and uncommon terms can be better served by lexical overlap. The current lexical score is a simple term-overlap rank, not a trained reranker or BM25 implementation.

**Why Oracle vector storage?** The project already uses Oracle, and the optional vector store avoids introducing another database solely for knowledge retrieval. The current configuration uses cosine distance and index type NONE. Measure query cost as the corpus grows before choosing an index or another vector store.

## 18. Algorithm alternatives and selection criteria

### Synthetic generation

Current choice combines seasonal terms, previous-value persistence, state transitions and noise. It can generate reproducible distributions once a seed is added, and it is easy to explain. The current random generator does not provide a configured reproducible seed.

Independent Gaussian noise is simpler but lacks temporal persistence. ARIMA can model autocorrelation and differencing from observed series, with model selection and residual checks. A physical simulator is appropriate when equipment dynamics and calibration data are available. LSTM or transformer time-series models can learn complex patterns but require representative training data and evaluation.

### Forecasting

Current linear regression fits value against elapsed hours, computes slope and intercept, and estimates intervals from residual variance. It uses at most 500 points, filters to the latest unit and requires at least eight points. The requested horizon is 1 to 48 points. A median positive interval sets future timestamps. Degenerate time variance produces a zero slope.

A last-value forecast is a useful baseline for stable signals. Exponential smoothing adapts to changing levels. Seasonal methods can capture repeating daily cycles. Gradient-boosted trees can use lag and calendar features. Compare them using time-ordered holdouts and the same horizon, with MAE and interval coverage. The regression has not been shown to outperform these alternatives.

### Adaptive control

Current mode estimates a short trend from up to eight recent department values and normalizes the forecast against the department baseline. The feedback error is 75 minus the predicted percentage. The adjustment is 0.15 times the error, capped at three percentage points per optimization call. The resulting target is clamped to 0–100.

The short trend uses sample position and can mix assets. A more rigorous version should use per-asset timestamps, a meaningful department objective and stale-data checks. PID control can account for accumulated error. Model predictive control can optimize a calibrated plant model under constraints. Reinforcement learning needs a reward, training environment and extensive validation. The current choice is inexpensive and inspectable for a demonstration.

### LLM and retrieval

A local instruction model provides flexible explanations and optional suggestions. Templates can be more reliable for a fixed set of report types. A hosted model may reduce local hosting effort but changes cost and data handling. RAG adds reference material without changing model weights. Fine-tuning is useful for behavior or style when suitable training examples exist. It does not automatically provide current city readings.

## 19. Local setup and verification checklist

1. Load an instruction model in LM Studio and start the local server.
2. Set AI_ENABLED=true and AI_MODEL_PROVIDER=openai in the Compose environment.
3. Set AI_BASE_URL to the host origin and AI_CHAT_MODEL to the exact loaded model ID.
4. Rebuild and restart the API. Leave RAG disabled until the chat path works.
5. Select a department and request a suggestion. Check the reason and percentage before applying it.
6. For RAG, load a compatible embedding model, set AI_EMBEDDING_PROVIDER=openai, AI_EMBEDDING_MODEL to its ID, AI_VECTORSTORE_PROVIDER=oracle and RAG_ENABLED=true. Prepare reference documents for retrieval.
7. Verify model availability, response shape, latency, forecast agreement and retrieval relevance with representative examples.

Example Docker environment for chat only

~~~dotenv
AI_ENABLED=true
AI_MODEL_PROVIDER=openai
AI_BASE_URL=http://host.docker.internal:1234
AI_CHAT_MODEL=replace-with-loaded-model-id
AI_EMBEDDING_PROVIDER=none
AI_VECTORSTORE_PROVIDER=none
RAG_ENABLED=false
~~~

## 20. Interview answer

We chose a transparent statistical simulation for synthetic telemetry, linear regression for an interpretable forecast baseline and bounded feedback for adaptive controls. These methods run without a language model and can be tested with known inputs. Spring AI connects our Spring Boot service to an optional locally hosted instruction model using an OpenAI-compatible endpoint. We use ChatClient to assemble prompts and parse suggestions in Java. Optional RAG uses embeddings and Oracle vector storage to retrieve reference passages. We would choose more complex models only after measuring forecast accuracy, response quality, latency and operating cost on representative data.
