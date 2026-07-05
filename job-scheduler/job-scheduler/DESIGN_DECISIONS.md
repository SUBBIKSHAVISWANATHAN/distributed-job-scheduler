# Design Decisions Document

## 1. Atomic Job Claiming — The Core Concurrency Problem

### Decision
Use a **conditional UPDATE** query at the database level to claim jobs, rather than pessimistic locks (`SELECT ... FOR UPDATE`) or application-level distributed locks.

### Why
```sql
UPDATE jobs SET status='CLAIMED', claimed_by=:worker, claimed_at=:now
WHERE id=:jobId AND status=:expectedStatus
```

This single SQL statement is **atomic by definition**: the database guarantees that the `WHERE` clause and `SET` happen as one indivisible operation. If two workers race to claim the same job, exactly one will get `updatedRows = 1` and the other will get `0`. No double-execution is possible.

### Trade-offs
| Approach | Pros | Cons |
|----------|------|------|
| **Conditional UPDATE (chosen)** | Zero contention, no locks held, scales horizontally | Requires re-read after claim |
| Pessimistic locking (`FOR UPDATE`) | Simple mental model | Holds row locks, limits throughput, deadlock risk |
| Distributed lock (Redis/Zookeeper) | Works across DB types | Extra infrastructure, complexity, failure modes |
| Optimistic locking only (`@Version`) | Built into JPA | Version conflicts require retry loops, more application code |

### Result
Our approach gives **exactly-once job execution** with zero lock contention. The `@Version` column on `Job` serves as a secondary safety net but is not the primary concurrency mechanism.

---

## 2. Worker Architecture — Embedded vs. Separate Process

### Decision
The worker is embedded in the same Spring Boot application as the API server, but is **designed for distribution**: it can be extracted into a standalone worker process by running additional instances with a different `scheduler.worker-name` and `server.port`.

```bash
# Instance 1: API + Worker
java -jar app.jar --scheduler.worker-name=worker-1

# Instance 2: Worker only (same DB)
java -jar app.jar --scheduler.worker-name=worker-2 --server.port=8081
```

### Why
- For a project of this scope, a separate deployable would add operational complexity without architectural benefit
- The **shared-database polling pattern** is battle-tested (used by Sidekiq, Quartz, Hangfire)
- Multiple instances against the same database **is** distributed — the atomic claim query ensures they don't conflict
- All concurrency safety is in the database, not in process-level coordination

### Trade-offs
| Approach | Pros | Cons |
|----------|------|------|
| **Embedded + multi-instance (chosen)** | Simple deployment, one artifact, proven pattern | Workers share API process memory |
| Separate deployable | Clean separation of concerns | Two build artifacts, separate deployment pipeline |
| Message queue (RabbitMQ/Kafka) | True async, backpressure | Significant infrastructure overhead, eventual consistency |

---

## 3. Retry Strategies — Configurable Per Queue

### Decision
Support three retry strategies configured per queue: **FIXED_DELAY**, **LINEAR_BACKOFF**, and **EXPONENTIAL_BACKOFF**. The retry delay calculation is a pure function in `RetryPolicyCalculator`, separate from the scheduler service.

### Formula
| Strategy | Delay | Example (base=5s) |
|----------|-------|--------------------|
| FIXED_DELAY | `base` | 5s, 5s, 5s |
| LINEAR_BACKOFF | `base × attempt` | 5s, 10s, 15s |
| EXPONENTIAL_BACKOFF | `base × 2^(attempt-1)` | 5s, 10s, 20s |

### Why
- **Pure function**: easy to unit test without database or scheduler dependencies
- **Queue-level config**: different queues can have different retry behaviors (e.g., email queue retries aggressively, payment queue backs off exponentially)
- Separating `RetryPolicyCalculator` from `WorkerSchedulerService` follows the **Single Responsibility Principle**

---

## 4. Job Lifecycle — SCHEDULED Status for Delayed/Cron Jobs

### Decision
Introduce a `SCHEDULED` status for jobs that have a future `runAt` time. The lifecycle is:

```
Created → SCHEDULED (if runAt > now) → QUEUED (when time arrives) → CLAIMED → RUNNING → COMPLETED
Created → QUEUED (if runAt <= now) → CLAIMED → RUNNING → COMPLETED
```

### Why
- Makes it visible in the dashboard which jobs are waiting for their scheduled time vs. ready to execute
- Separates "waiting for time" (SCHEDULED) from "ready but waiting for a worker" (QUEUED)
- Essential for CRON jobs — they are created in SCHEDULED status and promoted to QUEUED by the poll loop

---

## 5. CRON Job Implementation — Parent-Child Pattern

### Decision
CRON jobs use a **parent-child pattern**: when a CRON job completes, the scheduler creates a new child job with the same cron expression, calculated `runAt` for the next occurrence, and a `cron_parent_id` linking back to the original job.

### Why
- Each execution is a separate `Job` row with its own execution history, logs, and status
- Easy to audit: you can trace the full lineage of a recurring job
- No complex scheduler state — the database itself tracks what needs to happen next
- The `hasPendingCronChild()` check prevents duplicate scheduling

### Alternative Considered
A single job row that resets itself after each execution. Rejected because it loses execution history and makes debugging harder.

---

## 6. Batch Jobs — Shared Batch ID

### Decision
Batch jobs are created via a single API call (`POST /jobs/batch`). Each job in the batch gets its own `Job` row but shares a `batch_id` (UUID) for grouping.

### Why
- Simple to implement — no complex dependency graph
- Each job in the batch is independently retryable, deletable, and trackable
- The `batch_id` allows dashboard filtering and progress tracking
- Atomicity: all jobs in a batch are created in a single transaction

---

## 7. Graceful Shutdown

### Decision
Implement `@PreDestroy` shutdown handler that:
1. Sets `shuttingDown` flag to reject new claims
2. Waits up to 30 seconds for active jobs to complete
3. Resets any still-running jobs to QUEUED
4. Marks the worker as OFFLINE in the database

### Why
- Prevents jobs from getting stuck in RUNNING status when a worker goes down
- Active job tracking via `ConcurrentHashMap.newKeySet()` is thread-safe and lock-free
- The ThreadPoolTaskExecutor is configured with `waitForTasksToCompleteOnShutdown=true`
- Jobs reset to QUEUED will be picked up by surviving workers

---

## 8. Database Choice — MySQL with H2 for Development

### Decision
Use **MySQL 8** for production (via Docker Compose) and **H2 in-memory** for local development and testing.

### Why
- MySQL is production-grade, supports the atomic UPDATE pattern reliably
- H2 with `MODE=MySQL` compatibility allows fast local development without Docker
- Spring profiles (`local`, `docker`, `test`) switch datasources transparently
- JPA's `ddl-auto: update` in prod, `create-drop` in test — schema always matches entities

---

## 9. Frontend — Polling with Smart Diff

### Decision
The dashboard polls the API every 3-5 seconds. To prevent UI "blinking," we compare new data against a React ref before updating state.

```javascript
if (JSON.stringify(newJobs) !== JSON.stringify(jobsRef.current)) {
    jobsRef.current = newJobs;
    setJobs(newJobs);
}
```

### Why
- Simpler than WebSockets for this scope
- Only triggers a React re-render when data actually changes
- No blinking/flashing on unchanged data
- WebSocket support can be added later without changing the architecture

### Trade-off
Polling adds slight latency (up to 3s) before UI reflects changes. For a job scheduler dashboard, this is acceptable.

---

## 10. API Design — RESTful Resource Hierarchy

### Decision
Use nested resource URLs reflecting ownership:
```
/api/projects/{projectId}/queues/{queueId}/jobs/{jobId}
```

### Why
- Enforces ownership at every level (you can't access a queue without owning its project)
- Clean, predictable URL patterns
- Pagination via Spring's `Pageable` with sensible defaults (`size=20`)
- Consistent error responses via `GlobalExceptionHandler` with structured `ApiError` bodies

---

## 11. Security — JWT + BCrypt

### Decision
Stateless JWT authentication with BCrypt password hashing.

### Why
- JWT tokens are self-contained — no server-side session storage
- 24-hour expiration balances security with usability
- BCrypt with default strength (10 rounds) is industry standard
- Every API endpoint (except `/api/auth/**` and Swagger) requires a valid token

---

## 12. Testing Strategy

### Decision
Focus unit tests on **critical paths**: job claiming concurrency, retry logic, service-layer business rules.

### Coverage
| Component | What's Tested |
|-----------|---------------|
| `RetryPolicyCalculator` | All 3 strategies, edge cases (attempt=1, large exponents) |
| `WorkerSchedulerService` | Atomic claim race (win/lose), retry vs. DLQ decision, concurrency limit enforcement, graceful shutdown, CRON rescheduling |
| `JobService` | IMMEDIATE/DELAYED/CRON creation, batch creation, retry eligibility, delete cascade |

### Why
- Tests verify the **hardest bugs to catch manually**: race conditions, off-by-one in retry counts, cron scheduling
- Mockito isolates each unit from the database
- `ReflectionTestUtils` tests private methods (`handleFailure`) that encode critical business rules

---

## 13. Rate Limiting (Bonus)

### Decision
Implement a per-IP sliding-window rate limiter as a servlet filter (`RateLimitFilter`). Each client is limited to **100 requests per 60-second window**. Exceeding this returns HTTP 429 with `Retry-After` header.

### Why
- Protects the API from abuse, accidental infinite loops in clients, and DDoS
- Per-IP granularity is simple and effective for single-instance deployments
- Response headers (`X-RateLimit-Limit`, `X-RateLimit-Remaining`) let clients self-throttle
- Auth endpoints (`/api/auth/**`) and Swagger are excluded to not block login flows

### Trade-off
In-memory buckets don't share state across multiple backend instances. For a truly distributed rate limiter, Redis + a sliding-window algorithm (e.g., token bucket) would be needed. The current approach is production-ready for single-instance and demonstrates the pattern.

---

## 14. Role-Based Access Control (Bonus)

### Decision
Add a `UserRole` enum (`ADMIN`, `MEMBER`) to the `User` entity. The role is stored in the database and returned in the JWT auth response.

### Why
- **ADMIN** can manage all resources across the platform (view all workers, system metrics)
- **MEMBER** can only manage their own projects and queues (enforced by the `owner_id` FK check in every service method)
- The role is included in the `AuthResponse` so the frontend can show/hide admin-only UI elements

### Implementation
- `User.role` column with `@Enumerated(EnumType.STRING)`, defaults to `MEMBER`
- Auth response includes `role` field for frontend RBAC decisions
- Ownership checks in service layer enforce data isolation between users
