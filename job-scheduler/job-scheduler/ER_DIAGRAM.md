# ER Diagram (Entity-Relationship)

## Relational Schema

```
┌──────────────────┐
│      USERS       │
├──────────────────┤
│ PK id            │ BIGINT AUTO_INCREMENT
│    username      │ VARCHAR(100) UNIQUE NOT NULL
│    email         │ VARCHAR(150) UNIQUE NOT NULL
│    password      │ VARCHAR(255) NOT NULL (BCrypt hash)
│    created_at    │ TIMESTAMP NOT NULL
└──────┬───────────┘
       │ 1
       │
       │ owns (1:N)
       │
       │ N
┌──────▼───────────┐
│     PROJECTS     │
├──────────────────┤
│ PK id            │ BIGINT AUTO_INCREMENT
│ FK owner_id      │→ users(id) ON DELETE CASCADE
│    name          │ VARCHAR(150) NOT NULL
│    description   │ VARCHAR(1000)
│    created_at    │ TIMESTAMP NOT NULL
│    updated_at    │ TIMESTAMP
├──────────────────┤
│ IDX idx_project_owner (owner_id)
└──────┬───────────┘
       │ 1
       │
       │ contains (1:N)
       │
       │ N
┌──────▼───────────────────┐
│         QUEUES           │
├──────────────────────────┤
│ PK id                    │ BIGINT AUTO_INCREMENT
│ FK project_id            │→ projects(id) ON DELETE CASCADE
│    name                  │ VARCHAR(150) NOT NULL
│    priority              │ INT NOT NULL DEFAULT 0
│    concurrency_limit     │ INT NOT NULL DEFAULT 1
│    retry_count           │ INT NOT NULL DEFAULT 3
│    retry_strategy        │ ENUM('FIXED_DELAY','LINEAR_BACKOFF','EXPONENTIAL_BACKOFF')
│    retry_delay_ms        │ BIGINT NOT NULL DEFAULT 5000
│    paused                │ BOOLEAN NOT NULL DEFAULT FALSE
│    created_at            │ TIMESTAMP NOT NULL
│    updated_at            │ TIMESTAMP
├──────────────────────────┤
│ IDX idx_queue_project (project_id)
│ IDX idx_queue_priority (priority)
└──────┬───────────────────┘
       │ 1
       │
       │ holds (1:N)
       │
       │ N
┌──────▼───────────────────┐
│          JOBS            │
├──────────────────────────┤
│ PK id                    │ BIGINT AUTO_INCREMENT
│ FK queue_id              │→ queues(id) ON DELETE CASCADE
│    name                  │ VARCHAR(150) NOT NULL
│    type                  │ ENUM('IMMEDIATE','DELAYED','SCHEDULED','CRON','BATCH')
│    payload               │ TEXT
│    status                │ ENUM('QUEUED','SCHEDULED','CLAIMED','RUNNING',
│                          │      'RETRY_SCHEDULED','COMPLETED','FAILED','DEAD_LETTER')
│    cron_expression       │ VARCHAR(100) — for CRON jobs
│    batch_id              │ VARCHAR(60)  — links batch siblings
│    cron_parent_id        │ BIGINT       — traces cron lineage
│    run_at                │ TIMESTAMP NOT NULL
│    attempt_count         │ INT NOT NULL DEFAULT 0
│    max_attempts          │ INT NOT NULL DEFAULT 3
│    claimed_by            │ VARCHAR(150) — worker name
│    claimed_at            │ TIMESTAMP
│    last_failure_reason   │ VARCHAR(2000)
│    created_at            │ TIMESTAMP NOT NULL
│    updated_at            │ TIMESTAMP
│    version               │ BIGINT DEFAULT 0 (optimistic lock)
├──────────────────────────┤
│ IDX idx_job_queue (queue_id)
│ IDX idx_job_status (status)
│ IDX idx_job_run_at (run_at)
│ IDX idx_job_status_run_at (status, run_at) — composite for poll queries
│ IDX idx_job_batch (batch_id)
│ IDX idx_job_cron_parent (cron_parent_id)
└──────┬───────────────────┘
       │ 1                1                1
       │                  │                │
       │ has (1:N)        │ has (1:N)      │ has (0..1)
       │                  │                │
       │ N                N                │ 1
┌──────▼──────────┐ ┌─────▼─────────┐ ┌───▼──────────────┐
│ JOB_EXECUTIONS  │ │   JOB_LOGS    │ │ DEAD_LETTER_QUEUE│
├─────────────────┤ ├───────────────┤ ├──────────────────┤
│PK id            │ │PK id          │ │PK id             │
│FK job_id        │ │FK job_id      │ │FK job_id (UNIQUE)│
│   worker_name   │ │   level       │ │   final_failure  │
│   attempt_number│ │   message     │ │     _reason      │
│   start_time    │ │   created_at  │ │   total_attempts │
│   end_time      │ │               │ │   moved_at       │
│   duration_ms   │ └───────────────┘ └──────────────────┘
│   outcome       │
│   failure_reason│
└─────────────────┘


┌──────────────────────────┐        ┌──────────────────────────┐
│      RETRY_POLICIES      │        │        WORKERS           │
├──────────────────────────┤        ├──────────────────────────┤
│ PK id                    │        │ PK id                    │
│ FK queue_id (UNIQUE)     │        │    name (UNIQUE)         │
│    strategy              │        │    status                │
│    base_delay_ms         │        │    last_seen             │
│    max_attempts          │        │    created_at            │
└──────────────────────────┘        └──────┬───────────────────┘
                                          │ 1
                                          │
                                          │ has (1:N)
                                          │
                                          │ N
                                   ┌──────▼───────────────────┐
                                   │   WORKER_HEARTBEATS      │
                                   ├──────────────────────────┤
                                   │ PK id                    │
                                   │ FK worker_id             │
                                   │    status                │
                                   │    recorded_at           │
                                   └──────────────────────────┘
```

## Key Design Decisions for the Schema

### Primary Keys
All tables use `BIGINT AUTO_INCREMENT` primary keys for simplicity, database-native sequence generation, and efficient B-tree indexing.

### Foreign Keys & Cascading
- `projects.owner_id → users.id` — CASCADE DELETE: deleting a user removes all their projects
- `queues.project_id → projects.id` — CASCADE DELETE: deleting a project removes its queues
- `jobs.queue_id → queues.id` — CASCADE DELETE: deleting a queue removes its jobs
- `job_executions.job_id`, `job_logs.job_id`, `dead_letter_queue.job_id` — Application-level cascade (deleted before job via service layer to maintain control)

### Indexes & Performance
| Index | Purpose |
|-------|---------|
| `idx_job_status_run_at` | **Critical poll query** — the worker uses `WHERE status IN (...) AND run_at <= NOW()` on every poll cycle |
| `idx_job_queue` | Filter by queue for job listing |
| `idx_queue_priority` | Priority-ordered queue dispatch |
| `idx_job_batch` | Batch job grouping queries |
| `idx_worker_name` (unique) | Fast worker upsert by name |
| `idx_heartbeat_worker` | Heartbeat history per worker |

### Normalization
- Schema is in **3NF**: no transitive dependencies, every non-key column depends on the whole key
- `retry_policies` is a standalone table for auditability, but runtime retry config lives directly on `queues` to avoid an extra JOIN on every poll cycle (denormalization trade-off for performance)

### Optimistic Locking
The `jobs.version` column uses `@Version` (JPA optimistic locking) as a safety net. The primary concurrency control is the **atomic conditional UPDATE** in `claimJob()`, which is lock-free and database-level safe.

