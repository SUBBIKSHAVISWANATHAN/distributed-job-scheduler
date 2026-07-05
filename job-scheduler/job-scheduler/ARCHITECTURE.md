# Architecture Diagram

## High-Level System Architecture

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           CLIENTS                                          │
│  ┌──────────────┐   ┌──────────────┐   ┌──────────────┐                   │
│  │ Web Dashboard │   │  REST Client │   │  Swagger UI  │                   │
│  │  (React SPA)  │   │  (curl/etc)  │   │   /swagger   │                   │
│  └──────┬───────┘   └──────┬───────┘   └──────┬───────┘                   │
└─────────┼──────────────────┼──────────────────┼───────────────────────────┘
          │                  │                  │
          │        HTTP / REST (JSON)           │
          │                  │                  │
┌─────────▼──────────────────▼──────────────────▼───────────────────────────┐
│                      API GATEWAY LAYER                                    │
│  ┌─────────────────────────────────────────────────────────────────┐      │
│  │                 Spring Security (JWT Auth)                      │      │
│  │  • Bearer token validation on every request                     │      │
│  │  • BCrypt password hashing                                      │      │
│  │  • Stateless session management                                 │      │
│  └─────────────────────────────────────────────────────────────────┘      │
│                                                                          │
│  ┌────────────┐ ┌────────────┐ ┌────────────┐ ┌────────────┐            │
│  │    Auth    │ │  Project   │ │   Queue    │ │    Job     │            │
│  │ Controller │ │ Controller │ │ Controller │ │ Controller │            │
│  └─────┬──────┘ └─────┬──────┘ └─────┬──────┘ └─────┬──────┘            │
│        │              │              │              │                    │
│  ┌────────────┐ ┌────────────┐ ┌────────────┐ ┌────────────┐            │
│  │    Metrics  │ │   Worker   │ │  (Batch    │ │  (Retry    │            │
│  │ Controller  │ │ Controller │ │  endpoint) │ │  endpoint) │            │
│  └─────┬──────┘ └─────┬──────┘ └────────────┘ └────────────┘            │
└────────┼──────────────┼──────────────────────────────────────────────────┘
         │              │
┌────────▼──────────────▼──────────────────────────────────────────────────┐
│                      SERVICE LAYER                                       │
│                                                                          │
│  ┌────────────┐ ┌────────────┐ ┌────────────┐ ┌────────────┐            │
│  │    Auth    │ │  Project   │ │   Queue    │ │    Job     │            │
│  │  Service   │ │  Service   │ │  Service   │ │  Service   │            │
│  └────────────┘ └────────────┘ └────────────┘ └────────────┘            │
│                                                                          │
│  ┌────────────┐ ┌────────────┐                                           │
│  │  Metrics   │ │   Worker   │                                           │
│  │  Service   │ │  Service   │                                           │
│  └────────────┘ └────────────┘                                           │
└──────────────────────────────────────────────────────────────────────────┘
         │
┌────────▼─────────────────────────────────────────────────────────────────┐
│                   SCHEDULER / WORKER LAYER                               │
│                                                                          │
│  ┌─────────────────────────────────────────────────────────────────┐      │
│  │            WorkerSchedulerService (background threads)          │      │
│  │                                                                 │      │
│  │  • Poll loop (@Scheduled, fixedDelay=3s)                       │      │
│  │    1. Promote SCHEDULED → QUEUED (when runAt arrives)           │      │
│  │    2. Reschedule completed CRON jobs (next occurrence)          │      │
│  │    3. For each non-paused queue (ordered by priority ↓):        │      │
│  │       a. Check concurrency limit vs running/claimed count       │      │
│  │       b. Find eligible candidates (QUEUED/RETRY_SCHEDULED)      │      │
│  │       c. Atomically CLAIM via conditional UPDATE                │      │
│  │       d. Execute job async in thread pool                       │      │
│  │                                                                 │      │
│  │  • Heartbeat loop (@Scheduled, fixedDelay=10s)                  │      │
│  │    – Upserts worker record + heartbeat entry                    │      │
│  │                                                                 │      │
│  │  • Graceful shutdown (@PreDestroy)                               │      │
│  │    – Stops accepting new jobs                                   │      │
│  │    – Waits up to 30s for running jobs                           │      │
│  │    – Resets stuck jobs to QUEUED                                │      │
│  │    – Marks worker OFFLINE                                       │      │
│  └─────────────────────────────────────────────────────────────────┘      │
│                                                                          │
│  ┌────────────────────────┐  ┌────────────────────────┐                  │
│  │  RetryPolicyCalculator │  │  ThreadPoolTaskExecutor │                  │
│  │  • FIXED_DELAY         │  │  • corePoolSize: 4      │                  │
│  │  • LINEAR_BACKOFF      │  │  • maxPoolSize: 16      │                  │
│  │  • EXPONENTIAL_BACKOFF │  │  • queueCapacity: 200   │                  │
│  └────────────────────────┘  └────────────────────────┘                  │
└──────────────────────────────────────────────────────────────────────────┘
         │
┌────────▼─────────────────────────────────────────────────────────────────┐
│                   DATA ACCESS LAYER (Spring Data JPA)                    │
│                                                                          │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐      │
│  │   User   │ │ Project  │ │  Queue   │ │   Job    │ │  Worker  │      │
│  │   Repo   │ │   Repo   │ │   Repo   │ │   Repo   │ │   Repo   │      │
│  └──────────┘ └──────────┘ └──────────┘ └──────────┘ └──────────┘      │
│                                                                          │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐                   │
│  │  JobExec │ │  JobLog  │ │   DLQ    │ │Heartbeat │                   │
│  │   Repo   │ │   Repo   │ │   Repo   │ │   Repo   │                   │
│  └──────────┘ └──────────┘ └──────────┘ └──────────┘                   │
└──────────────────────────────────────────────────────────────────────────┘
         │
┌────────▼─────────────────────────────────────────────────────────────────┐
│                        DATABASE (MySQL / H2)                             │
│                                                                          │
│  MySQL 8 in production/Docker, H2 in-memory for local/test              │
│  Tables: users, projects, queues, jobs, job_executions,                 │
│          job_logs, dead_letter_queue, retry_policies,                    │
│          workers, worker_heartbeats                                      │
└──────────────────────────────────────────────────────────────────────────┘


## Job Lifecycle State Machine

  ┌──────────────┐
  │  Job Created │
  └──────┬───────┘
         │
         ▼
  ┌──────────────┐   runAt in future   ┌──────────────┐
  │   QUEUED     │◄────────────────────│  SCHEDULED   │
  └──────┬───────┘   (auto-promoted    └──────────────┘
         │            when time arrives)
         ▼
  ┌──────────────┐
  │   CLAIMED    │  (atomic UPDATE, prevents double-claiming)
  └──────┬───────┘
         │
         ▼
  ┌──────────────┐
  │   RUNNING    │  (async execution in thread pool)
  └──────┬───────┘
         │
    ┌────┴────┐
    │         │
    ▼         ▼
 SUCCESS    FAILURE
    │         │
    ▼         ▼
┌────────┐  attempts < max?
│COMPLETED│   │
└────────┘   ├──── YES ──► RETRY_SCHEDULED ──► QUEUED (after delay)
             │
             └──── NO ───► DEAD_LETTER


## Distributed Worker Architecture

  ┌─────────────┐    ┌─────────────┐    ┌─────────────┐
  │  Worker-1   │    │  Worker-2   │    │  Worker-N   │
  │  (embedded) │    │  (standalone)│    │  (standalone)│
  │  port:8080  │    │  port:8081  │    │  port:808N  │
  └──────┬──────┘    └──────┬──────┘    └──────┬──────┘
         │                  │                  │
         └────────┬─────────┴─────────┬────────┘
                  │                   │
                  ▼                   ▼
         ┌──────────────┐    ┌──────────────┐
         │   MySQL DB   │    │ Atomic CLAIM  │
         │  (shared)    │◄───│   (UPDATE     │
         │              │    │    WHERE...)  │
         └──────────────┘    └──────────────┘

  Multiple workers can run against the same database.
  The atomic UPDATE-based claim ensures exactly-once execution.
  Each worker identifies itself via scheduler.worker-name.

  Start additional workers:
    java -jar app.jar --spring.profiles.active=local \
      --scheduler.worker-name=worker-2 --server.port=8081

