# Sports Event Tracker

A Java 21 / Spring Boot 3 microservice that tracks live sports events and periodically publishes score updates to **RocketMQ**.

## Table of Contents
- [Architecture](#architecture)
- [Quick Start (Docker Compose)](#quick-start-docker-compose)
- [Running Locally](#running-locally)
- [API Reference](#api-reference)
- [Running Tests](#running-tests)
- [Design Decisions](#design-decisions)
- [AI Usage Documentation](#ai-usage-documentation)

---

## Architecture

```
POST /events/status
        │
        ▼
  EventService          (in-memory state: ConcurrentHashMap)
        │
        ▼
  EventSchedulerService (one ScheduledFuture per live event)
        │  fires every 10 s
        ▼
  ExternalApiClient     (RestClient + Resilience4j Circuit Breaker + Retry)
        │
        ▼
  MessagePublisher      (RocketMQTemplate → topic: "score-updates")
```

**Key components:**

| Class | Responsibility |
|---|---|
| `EventController` | REST endpoints: `POST /events/status`, `GET /events`, `GET /events/{id}` |
| `EventService` | Owns in-memory state; starts/stops scheduler on transitions |
| `EventSchedulerService` | Creates/cancels one `ScheduledFuture` per live event |
| `ExternalApiClient` | Calls external score API with Circuit Breaker + Retry |
| `MessagePublisher` | Publishes `ScoreMessage` to RocketMQ with Retry |
| `MockScoreController` | Built-in mock of the external API (for local/demo use) |

---

## Quick Start (Docker Compose)

Prerequisites: Docker & Docker Compose.

```bash
git clone <your-repo-url>
cd sports-event-tracker
docker-compose up --build
```

The app will be available at `http://localhost:8080`.

**Test the flow:**

```bash
# Mark event as live
curl -X POST http://localhost:8080/events/status \
  -H "Content-Type: application/json" \
  -d '{"eventId": "match-101", "status": "live"}'

# Watch scores being published to RocketMQ every 10 seconds (see app logs)
docker-compose logs -f app

# Mark event as not live (stops polling)
curl -X POST http://localhost:8080/events/status \
  -H "Content-Type: application/json" \
  -d '{"eventId": "match-101", "status": "not_live"}'
```

---

## Running Locally

Prerequisites: Java 21, Gradle, a running RocketMQ NameServer on `localhost:9876`.

**Start RocketMQ only:**
```bash
docker-compose up namesrv broker
```

**Run the app:**
```bash
./gradlew bootRun
```

**With a real external API:**
```bash
EXTERNAL_API_BASE_URL=https://your-real-api.example.com/scores ./gradlew bootRun
```

**Useful endpoints:**

| URL | Description |
|---|---|
| `http://localhost:8080/swagger-ui.html` | Interactive API docs |
| `http://localhost:8080/actuator/health` | Health + Circuit Breaker state |
| `http://localhost:8080/actuator/circuitbreakers` | CB metrics |

---

## API Reference

### POST `/events/status`
Updates the live status of a sports event.

**Request:**
```json
{ "eventId": "match-101", "status": "live" }
```
`status` accepts: `live` | `not_live`

**Response `200 OK`:**
```json
{ "eventId": "match-101", "status": "live", "message": "Status updated successfully" }
```

### GET `/events`
Returns all known events and their current status.

### GET `/events/{eventId}`
Returns the status of a single event. Returns `404` if unknown.

---

## Running Tests

```bash
# All tests
./gradlew test

# With report
./gradlew test jacocoTestReport
open build/reports/tests/test/index.html
```

**Test structure:**

| Test class | Type | What it covers |
|---|---|---|
| `EventControllerTest` | Unit (`@WebMvcTest`) | REST validation, HTTP status codes |
| `EventServiceTest` | Unit (`@MockitoExtension`) | State transitions, scheduler delegation |
| `EventSchedulerServiceTest` | Unit | Task lifecycle, error isolation |
| `MessagePublisherTest` | Unit | Topic name, template interaction |
| `ExternalApiClientTest` | Integration (WireMock) | HTTP calls, retry on 5xx, CB fallback |
| `EventFlowIntegrationTest` | Integration (WireMock + MockMvc) | Full async flow end-to-end |

---

## Design Decisions

### 1. Per-event `ScheduledFuture` over `@Scheduled`
`@Scheduled` is static and cannot be started/stopped per entity at runtime. Instead, `ThreadPoolTaskScheduler.scheduleAtFixedRate()` returns a `ScheduledFuture` that can be cancelled individually. A `ConcurrentHashMap<eventId, ScheduledFuture>` provides thread-safe management of active tasks.

### 2. `scheduleAtFixedRate` vs `scheduleWithFixedDelay`
`scheduleAtFixedRate` fires at predictable 10-second intervals regardless of task duration — ideal for real-time score polling. `scheduleWithFixedDelay` would cause drift under load. The dedicated scheduler thread pool (size 20) prevents concurrent executions of the same task under normal API latency.

### 3. Resilience4j: Retry → Circuit Breaker
Retry (3 attempts, 1s delay) is the outer decorator; Circuit Breaker is inner. This means transient errors are retried before the CB records a failure. Once the failure rate exceeds 50%, the CB opens for 30 seconds, preventing the scheduler from hammering a failing upstream.

### 4. RocketMQ over Kafka
Sporty Group's tech stack uses RocketMQ as the primary broker. Choosing it demonstrates familiarity with the target environment. The implementation is abstracted via `RocketMQTemplate`; switching to Kafka would require only a dependency swap and a one-line config change.

### 5. Self-contained mock for external API
`MockScoreController` at `/mock-api/scores/{eventId}` makes the app runnable out of the box with no external dependencies. The mock returns random scores to simulate a live match. In production, `EXTERNAL_API_BASE_URL` overrides this to a real endpoint.

### 6. In-memory state vs. persistence
The task specifies in-memory state. Production would use Redis or a distributed store to survive restarts and support horizontal scaling. The `ConcurrentHashMap` is safe for single-instance use.

### 7. Spring Boot Actuator + CB health indicator
`/actuator/circuitbreakers` exposes real-time CB state (CLOSED / OPEN / HALF_OPEN) without any extra code. Useful for debugging and alerting.

### 8. Java Records for DTOs
Records provide immutable, boilerplate-free DTOs. Combined with `@JsonIgnoreProperties(ignoreUnknown = true)`, they cleanly tolerate schema evolution from the upstream API.

---

## AI Usage Documentation

This project was developed with assistance from **Claude (Anthropic)** as an AI pair-programmer.

### What was AI-generated
- Initial scaffolding of service classes (`EventService`, `EventSchedulerService`, `ExternalApiClient`, `MessagePublisher`)
- Test structure and assertions (unit + integration test skeletons)
- `application.yml` Resilience4j configuration
- `README.md` structure and content

### How it was verified and improved
- **All generated code was reviewed line-by-line** for correctness, thread safety, and idiomatic Spring Boot 3 patterns.
- The `computeIfAbsent` pattern for idempotent scheduler starts was added manually after reviewing the generated `put`-based approach (which had a race condition).
- The `@DynamicPropertySource` + WireMock integration test pattern was chosen manually over the initially suggested `@SpringBootTest(properties = ...)` static approach.
- Resilience4j retry order (outer Retry → inner CB) was verified against the official documentation and corrected from the initially generated CB-outer configuration.
- Error handling in `processEvent` was strengthened to catch both `ExternalApiException` and generic `Exception` separately, with appropriate log levels.
