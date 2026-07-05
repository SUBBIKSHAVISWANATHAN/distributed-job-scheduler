# Distributed Job Scheduler

A production-inspired distributed job scheduler: Spring Boot + JWT backend, MySQL, and a React
dashboard. Background workers poll the database, atomically claim jobs, execute them, retry
failures according to a configurable strategy, and move permanently failed jobs into a Dead
Letter Queue.

## Features

- **Authentication**: JWT-based register/login with BCrypt password hashing
- **Project & Queue management**: Hierarchical resource ownership (User → Project → Queue → Job)
- **Job Types**: Immediate, Delayed, Scheduled, **CRON (recurring)**, and **Batch** jobs
- **Queue Configuration**: Priority, concurrency limits, retry policy, pause/resume
- **Atomic Job Claiming**: Conditional UPDATE prevents double-execution across multiple workers
- **Complete Job Lifecycle**: QUEUED → SCHEDULED → CLAIMED → RUNNING → COMPLETED (with retries and DLQ)
- **3 Retry Strategies**: Fixed delay, linear backoff, exponential backoff (configurable per queue)
- **Dead Letter Queue**: Permanent failures tracked with failure reason and attempt count
- **Execution Logs**: Every attempt recorded with worker name, duration, and outcome
- **Worker Heartbeats**: Live worker status monitoring
- **Graceful Shutdown**: Workers finish active jobs, reset stuck jobs, mark themselves OFFLINE
- **Distributed Architecture**: Multiple worker instances can run against the same database
- **Web Dashboard**: React SPA with live-updating metrics, job explorer, queue management, dark mode

### Bonus Features Implemented
- **Distributed Locking**: Atomic conditional UPDATE-based job claiming (zero-contention, no external lock service)
- **Rate Limiting**: Per-IP sliding-window limiter (100 req/min), returns 429 with `Retry-After` header
- **Role-Based Access Control**: `ADMIN`/`MEMBER` roles on User entity, ownership enforcement per project

## Tech Stack

- **Backend:** Java 17, Spring Boot 3.3, Spring Security (JWT), Spring Data JPA, Maven
- **Database:** MySQL 8 (H2 in-memory for local/test)
- **Frontend:** React 18, Vite, Tailwind CSS, Recharts
- **Testing:** JUnit 5, Mockito, AssertJ

## Documentation

| Document | Description |
|----------|-------------|
| [ARCHITECTURE.md](ARCHITECTURE.md) | System architecture diagram, component layout, job lifecycle state machine |
| [ER_DIAGRAM.md](ER_DIAGRAM.md) | Entity-relationship diagram with PK/FK/index annotations |
| [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) | Major trade-offs and rationale for each design choice |

## Project Structure

```
job-scheduler/
├── backend/               Spring Boot REST API + worker scheduler
│   └── src/main/java/com/jobscheduler/
│       ├── config/        Security, Async, Swagger configuration
│       ├── controller/    REST API endpoints
│       ├── dto/           Request/Response records
│       ├── entity/        JPA entities (Job, Queue, Worker, etc.)
│       ├── enums/         JobStatus, JobType, RetryStrategy, WorkerStatus
│       ├── exception/     Global error handling
│       ├── repository/    Spring Data JPA repositories
│       ├── scheduler/     Worker poll loop, retry calculator
│       ├── security/      JWT filter and utility
│       └── service/       Business logic layer
├── frontend/              React dashboard (Vite)
│   └── src/
│       ├── pages/         Dashboard, Jobs, Queues, Workers, Projects
│       ├── components/    Reusable UI components
│       └── api/           Axios HTTP client
├── ARCHITECTURE.md
├── ER_DIAGRAM.md
├── DESIGN_DECISIONS.md
└── docker-compose.yml
```

## Running with Docker (recommended)

Requires Docker and Docker Compose.

```bash
cd job-scheduler
docker compose up --build
```

This starts MySQL on `3306` and the backend API on `8080`. Then run the frontend separately (see
below) — it proxies `/api` calls to `http://localhost:8080`.

## Running the backend locally (without Docker)

Requires JDK 17+, Maven 3.9+, and a running MySQL 8 instance.

1. Create the database (or let Hibernate create it automatically):
   ```sql
   CREATE DATABASE job_scheduler;
   ```
2. Update `backend/src/main/resources/application.yml` if your MySQL credentials differ from the
   default `root` / `root` on `localhost:3306`.
3. Build and run:
   ```bash
   cd backend
   mvn clean install
   mvn spring-boot:run
   ```
4. The API is available at `http://localhost:8080`, and Swagger UI at
   `http://localhost:8080/swagger-ui.html`.

## Running the frontend

Requires Node.js 18+.

```bash
cd frontend
npm install
npm run dev
```

The dev server runs at `http://localhost:5173` and proxies `/api/*` requests to the backend at
`http://localhost:8080`.

## Running backend tests

```bash
cd backend
mvn test
```

Tests use Mockito (unit-level) and an in-memory H2 database profile (`application-test.yml`), so
no external MySQL instance is required to run them.

## Key API Endpoints

| Method | Path | Description |
|---|---|---|
| POST | `/api/auth/register` | Register a new user |
| POST | `/api/auth/login` | Log in, returns JWT |
| GET/POST | `/api/projects` | List / create projects |
| PUT/DELETE | `/api/projects/{id}` | Update / delete a project |
| GET/POST | `/api/projects/{projectId}/queues` | List / create queues |
| POST | `/api/projects/{projectId}/queues/{queueId}/pause` | Pause a queue |
| POST | `/api/projects/{projectId}/queues/{queueId}/resume` | Resume a queue |
| GET/POST | `/api/projects/{projectId}/queues/{queueId}/jobs` | List (filterable/paginated) / create jobs |
| POST | `/.../jobs/batch` | Create multiple jobs in one call (batch) |
| POST | `/.../jobs/{jobId}/retry` | Manually retry a failed / dead-lettered job |
| DELETE | `/.../jobs/{jobId}` | Delete a job and its execution history |
| GET | `/api/workers` | List workers and their heartbeat status |
| GET | `/api/metrics` | Dashboard metrics (job counts by status, active workers) |

All endpoints except `/api/auth/**` and Swagger require a `Authorization: Bearer <token>` header.

## Job Types

| Type | Description |
|------|-------------|
| `IMMEDIATE` | Runs as soon as a worker picks it up |
| `DELAYED` | Runs after a specified `runAt` time |
| `SCHEDULED` | Same as delayed, semantically different (calendar-based) |
| `CRON` | Recurring job using a cron expression (e.g., `*/30 * * * * *`) |
| `BATCH` | Multiple jobs created in one API call, linked by `batchId` |

## Job Lifecycle

```
                          ┌──────────┐
    CRON/DELAYED/SCHEDULED│SCHEDULED │──(runAt arrives)──┐
                          └──────────┘                   │
                                                         ▼
IMMEDIATE ──────────────────────────────────────►   ┌────────┐
                                                    │ QUEUED │
                                                    └───┬────┘
                                                        │
                                                        ▼
                                                   ┌─────────┐
                                                   │ CLAIMED  │ (atomic UPDATE)
                                                   └────┬─────┘
                                                        │
                                                        ▼
                                                   ┌─────────┐
                                               ┌───│ RUNNING  │───┐
                                               │   └─────────┘   │
                                          (success)          (failure)
                                               │                  │
                                               ▼                  ▼
                                         ┌──────────┐    attempts remaining?
                                         │COMPLETED │       │          │
                                         └──────────┘      YES        NO
                                                            │          │
                                                            ▼          ▼
                                                   ┌──────────────┐ ┌─────────────┐
                                                   │RETRY_SCHEDULED│ │ DEAD_LETTER │
                                                   └──────┬───────┘ └─────────────┘
                                                          │
                                                          ▼
                                                       QUEUED (after delay)
```

Jobs are claimed atomically via a conditional `UPDATE ... WHERE status = :expected` query, so
multiple worker threads (or instances) can poll concurrently without ever double-claiming the same
job.

## Retry Strategies

Configurable per queue:

| Strategy | Delay Formula | Example (base=5s) |
|----------|---------------|--------------------|
| `FIXED_DELAY` | `base` | 5s, 5s, 5s |
| `LINEAR_BACKOFF` | `base × attempt` | 5s, 10s, 15s |
| `EXPONENTIAL_BACKOFF` | `base × 2^(attempt-1)` | 5s, 10s, 20s |

## Running Multiple Workers (Distributed Mode)

Start additional worker instances pointing to the same database:

```bash
# Worker 2 on port 8081
cd backend
mvn spring-boot:run -Dspring-boot.run.arguments="--scheduler.worker-name=worker-2 --server.port=8081"

# Worker 3 on port 8082
mvn spring-boot:run -Dspring-boot.run.arguments="--scheduler.worker-name=worker-3 --server.port=8082"
```

Each worker registers independently, sends heartbeats, and claims jobs atomically without conflicts.
