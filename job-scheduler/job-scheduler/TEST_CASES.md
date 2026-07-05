# Complete Test Plan — Distributed Job Scheduler

> Open **http://localhost:5173** in your browser. Follow each section in order.

---

## 🔐 1. AUTHENTICATION

### Test 1.1 — Register a new user
1. You should see the **Login** page
2. Click **"Register"** link at the bottom
3. Fill in:
   - Username: `admin`
   - Email: `admin@test.com`
   - Password: `admin123`
4. Click **Register**
5. ✅ **Expected**: Redirected to Dashboard, sidebar shows "Signed in as **admin**"

### Test 1.2 — Logout
1. Click **Log out** at the bottom of the sidebar
2. ✅ **Expected**: Redirected to Login page

### Test 1.3 — Login with existing user
1. Enter: `admin` / `admin123`
2. Click **Sign in**
3. ✅ **Expected**: Redirected to Dashboard

### Test 1.4 — Login with wrong password
1. Log out first
2. Enter: `admin` / `wrongpassword`
3. ✅ **Expected**: Red error message "Invalid username or password"

### Test 1.5 — Duplicate registration
1. Go to Register page
2. Try registering with `admin` / `admin@test.com` again
3. ✅ **Expected**: Error "Username already taken"

---

## 📁 2. PROJECTS

### Test 2.1 — Create a project
1. Login as `admin`
2. Click **Projects** in sidebar
3. Click **New Project**
4. Fill in:
   - Name: `Email Service`
   - Description: `Handles all transactional emails`
5. Click **Create Project**
6. ✅ **Expected**: Project card appears with name and description

### Test 2.2 — Create a second project
1. Click **New Project**
   - Name: `Payment Processing`
   - Description: `Handles payment jobs`
2. ✅ **Expected**: Two project cards visible

### Test 2.3 — Edit a project
1. Click the edit (pencil) icon on "Payment Processing"
2. Change name to `Payment Gateway`
3. Click **Save Changes**
4. ✅ **Expected**: Name updated to "Payment Gateway"

### Test 2.4 — Delete a project
1. Click the delete (trash) icon on "Payment Gateway"
2. Confirm the deletion
3. ✅ **Expected**: Only "Email Service" remains

---

## 📬 3. QUEUES

### Test 3.1 — Create Queue with Fixed Delay retry
1. Click on **Email Service** project
2. Click **New Queue**
3. Fill in:
   - Name: `high-priority-emails`
   - Priority: `10`
   - Concurrency Limit: `3`
   - Retry Count: `3`
   - Retry Strategy: `FIXED_DELAY`
   - Retry Base Delay: `2000`
4. Click **Create Queue**
5. ✅ **Expected**: Queue card shows — Priority 10 · Concurrency 3 · Retries 3 (FIXED_DELAY)

### Test 3.2 — Create Queue with Exponential Backoff
1. Click **New Queue**
   - Name: `bulk-notifications`
   - Priority: `5`
   - Concurrency Limit: `2`
   - Retry Count: `2`
   - Retry Strategy: `EXPONENTIAL_BACKOFF`
   - Retry Base Delay: `3000`
2. ✅ **Expected**: Second queue card appears

### Test 3.3 — Create Queue with Linear Backoff
1. Click **New Queue**
   - Name: `low-priority-reports`
   - Priority: `1`
   - Concurrency Limit: `1`
   - Retry Count: `4`
   - Retry Strategy: `LINEAR_BACKOFF`
   - Retry Base Delay: `5000`
2. ✅ **Expected**: Third queue appears

### Test 3.4 — Pause a queue
1. Click the **pause** (⏸) icon on `bulk-notifications`
2. ✅ **Expected**: Badge changes from **ACTIVE** to **OFFLINE**

### Test 3.5 — Resume a queue
1. Click the **play** (▶) icon on `bulk-notifications`
2. ✅ **Expected**: Badge changes back to **ACTIVE**

### Test 3.6 — Edit a queue
1. Click pencil icon on `low-priority-reports`
2. Change Concurrency Limit to `2`
3. Click **Save Changes**
4. ✅ **Expected**: Shows "Concurrency 2"

---

## ⚡ 4. IMMEDIATE JOBS (Success Flow)

### Test 4.1 — Create an immediate job that succeeds
1. Click on `high-priority-emails` queue
2. Click **New Job**
3. Fill in:
   - Name: `welcome-email`
   - Type: `IMMEDIATE`
   - Payload: `{"to": "alice@example.com", "subject": "Welcome!"}`
4. Click **Create Job**
5. ✅ **Expected**: Job appears with status **QUEUED**
6. Wait 3-5 seconds, watch auto-refresh
7. ✅ **Expected**: Status changes to **COMPLETED**, Attempts shows `1 / 4`

### Test 4.2 — Create multiple immediate jobs
1. Create 3 more jobs quickly:
   - Name: `order-confirm` / Payload: `{"orderId": 101}`
   - Name: `password-reset` / Payload: `{"userId": 42}`
   - Name: `invoice-email` / Payload: `{"invoiceId": 500}`
2. ✅ **Expected**: All 3 appear as QUEUED, then transition to COMPLETED within ~10 seconds
3. ✅ **Note**: Since concurrency limit is 3, up to 3 can run simultaneously

---

## ❌ 5. FAILURE → RETRY → DEAD LETTER QUEUE

### Test 5.1 — Create a job that always fails
1. Still in `high-priority-emails` queue
2. Click **New Job**
   - Name: `failing-job`
   - Type: `IMMEDIATE`
   - Payload: `fail` ← this keyword triggers simulated failure
3. Click **Create Job**
4. ✅ **Expected flow** (watch over ~15 seconds):
   - `QUEUED` → `RUNNING` → `RETRY_SCHEDULED` (attempt 1 failed, retry in 2s)
   - → `QUEUED` → `RUNNING` → `RETRY_SCHEDULED` (attempt 2 failed, retry in 2s)
   - → `QUEUED` → `RUNNING` → `RETRY_SCHEDULED` (attempt 3 failed, retry in 2s)
   - → `QUEUED` → `RUNNING` → **`DEAD_LETTER`** (attempt 4 = max, moved to DLQ)
5. ✅ **Final state**: Status = `DEAD_LETTER`, Attempts = `4 / 4`

### Test 5.2 — Verify retry with Exponential Backoff
1. Go back to queues (browser back)
2. Click on `bulk-notifications` queue
3. Create job:
   - Name: `exp-backoff-test`
   - Type: `IMMEDIATE`
   - Payload: `this will fail`
4. ✅ **Expected**: Retries with increasing delays (3s, then 6s)
5. ✅ **Final state**: `DEAD_LETTER` after 3 attempts (retryCount=2, so maxAttempts=3)

### Test 5.3 — Manually retry a Dead Letter job
1. Find the `failing-job` (or `exp-backoff-test`) in DEAD_LETTER status
2. Click the **retry** (↻) icon
3. ✅ **Expected**: Status resets to `QUEUED`, Attempts resets to `0 / 4`
4. It will fail again and eventually go back to DEAD_LETTER (since payload still contains "fail")

---

## ⏰ 6. DELAYED & SCHEDULED JOBS

### Test 6.1 — Create a delayed job (runs in the future)
1. Go to `high-priority-emails` queue
2. Click **New Job**
   - Name: `delayed-reminder`
   - Type: `DELAYED`
   - Run At: **pick a time 1 minute from now**
   - Payload: `{"type": "reminder"}`
3. Click **Create Job**
4. ✅ **Expected**: Status = `SCHEDULED` (not QUEUED, because runAt is in the future)
5. Wait until the scheduled time arrives
6. ✅ **Expected**: Status changes `SCHEDULED` → `QUEUED` → `RUNNING` → `COMPLETED`

### Test 6.2 — Create a scheduled job
1. Click **New Job**
   - Name: `scheduled-report`
   - Type: `SCHEDULED`
   - Run At: **pick a time 2 minutes from now**
   - Payload: `{"report": "daily-summary"}`
2. ✅ **Expected**: Status = `SCHEDULED`, stays that way until the time arrives

### Test 6.3 — Filter by SCHEDULED status
1. Use the "Filter by status" dropdown → select `SCHEDULED`
2. ✅ **Expected**: Only the pending scheduled/delayed jobs appear

---

## 🔁 7. CRON (RECURRING) JOBS

### Test 7.1 — Create a CRON job (runs every 15 seconds)
1. Go to `high-priority-emails` queue
2. Click **New Job**
   - Name: `health-check`
   - Type: `CRON`
   - Cron Expression: `*/15 * * * * *`
   - Payload: `{"check": "database"}`
3. Click **Create Job**
4. ✅ **Expected**: Job created with status `SCHEDULED`, shows 🔁 icon with cron expression
5. Wait 15-20 seconds
6. ✅ **Expected**: Original job → `COMPLETED`, a **new child job** appears with same name
7. Wait another 15 seconds
8. ✅ **Expected**: Another child created — the job keeps recurring automatically!

### Test 7.2 — Create a CRON job that fails
1. Click **New Job**
   - Name: `failing-cron`
   - Type: `CRON`
   - Cron Expression: `*/20 * * * * *`
   - Payload: `fail forever`
2. ✅ **Expected**: Job runs, fails through retries, goes to DEAD_LETTER
3. ✅ Then a **new child** is auto-scheduled for the next occurrence (cron continues despite failure)

### Test 7.3 — Invalid cron expression
1. Click **New Job**
   - Name: `bad-cron`
   - Type: `CRON`
   - Cron Expression: `not-a-cron`
2. ✅ **Expected**: Error message "Invalid cron expression"

---

## 📦 8. BATCH JOBS

### Test 8.1 — Create a batch of jobs
1. Go to `high-priority-emails` queue
2. Click the **Batch** button (purple)
3. Fill in:
   - Batch Name: `user-onboarding`
   - Job 1 name: `send-welcome` / payload: `alice@mail.com`
   - Job 2 name: `create-profile` / payload: `{"userId": 1}`
4. Click **"+ Add another job"**
   - Job 3 name: `setup-preferences` / payload: `{"defaults": true}`
5. Click **Create Batch (3 jobs)**
6. ✅ **Expected**: 3 jobs appear, all with type `BATCH` and same 📦 batch ID
7. ✅ All 3 transition to COMPLETED within seconds

### Test 8.2 — Batch with a failing job
1. Click **Batch** button
   - Batch Name: `mixed-batch`
   - Job 1: `success-job` / payload: `normal`
   - Job 2: `fail-job` / payload: `fail`
   - Job 3: `another-success` / payload: `works`
2. ✅ **Expected**: Jobs 1 & 3 → COMPLETED, Job 2 → retries → DEAD_LETTER
3. ✅ All share the same batch ID

---

## 🗑️ 9. DELETE JOBS

### Test 9.1 — Delete a completed job
1. Find any `COMPLETED` job
2. Click the trash icon
3. Confirm deletion
4. ✅ **Expected**: Job disappears from the list

### Test 9.2 — Delete a Dead Letter job
1. Find a `DEAD_LETTER` job
2. Click trash icon → confirm
3. ✅ **Expected**: Job and all its execution history deleted

---

## ⏸️ 10. QUEUE PAUSE/RESUME

### Test 10.1 — Pause prevents job execution
1. Go back to Queues page
2. **Pause** the `high-priority-emails` queue
3. Go into that queue and create a new job:
   - Name: `paused-test`
   - Type: `IMMEDIATE`
4. ✅ **Expected**: Job stays in `QUEUED` — it is NOT picked up by workers
5. Wait 10+ seconds — still QUEUED

### Test 10.2 — Resume starts execution
1. Go back to Queues → click **Resume** (▶) on `high-priority-emails`
2. Go back into the queue
3. ✅ **Expected**: The `paused-test` job transitions to RUNNING → COMPLETED

---

## 🔄 11. CONCURRENCY LIMIT

### Test 11.1 — Verify concurrency is respected
1. Go to `low-priority-reports` queue (concurrency limit = 2)
2. Quickly create 5 jobs:
   - `job-A`, `job-B`, `job-C`, `job-D`, `job-E` (all IMMEDIATE, no payload)
3. Watch the status column closely
4. ✅ **Expected**: At most 2 jobs show `RUNNING` at the same time
5. Others wait in `QUEUED` until a slot frees up

---

## 📊 12. DASHBOARD METRICS

### Test 12.1 — Verify live dashboard
1. Click **Dashboard** in sidebar
2. ✅ **Expected**:
   - Cards show correct counts matching actual job statuses
   - Active Workers = 1
   - Green pulsing dot shows "Live · updated [time]"
   - Bar chart shows colored bars per status
   - Pie chart shows distribution donut

### Test 12.2 — Dashboard updates live
1. Keep Dashboard open
2. Open Jobs page in another tab and create a job
3. Switch back to Dashboard
4. ✅ **Expected**: Numbers updated within 5 seconds without manual refresh

---

## 👷 13. WORKERS

### Test 13.1 — Verify worker heartbeat
1. Click **Workers** in sidebar
2. ✅ **Expected**: `worker-1` appears with status **ACTIVE** and a recent "Last Seen" time
3. Wait 10 seconds
4. ✅ **Expected**: "Last Seen" timestamp updates (heartbeat every 10s)

---

## 🎯 14. PRIORITY ORDERING

### Test 14.1 — Higher priority queue gets served first
1. **Pause** all 3 queues
2. Create 1 job in `low-priority-reports` (priority 1): name=`low-p`
3. Create 1 job in `bulk-notifications` (priority 5): name=`mid-p`
4. Create 1 job in `high-priority-emails` (priority 10): name=`high-p`
5. **Resume** all 3 queues
6. ✅ **Expected**: `high-p` completes first, then `mid-p`, then `low-p`

---

## 🔍 15. STATUS FILTERS

### Test 15.1 — Filter jobs by status
1. Go to any queue with mixed job statuses
2. Use the "Filter by status" dropdown:
   - Select `COMPLETED` → only completed jobs shown ✅
   - Select `DEAD_LETTER` → only dead letter jobs shown ✅
   - Select `All` → everything shown ✅

---

## 📄 16. PAGINATION

### Test 16.1 — Verify pagination works
1. Go to a queue and create 12+ jobs (batch create helps)
2. ✅ **Expected**: Page shows 10 jobs with Prev/Next buttons
3. Click **Next** → shows remaining jobs
4. Click **Prev** → goes back to page 1

---

## 🧪 QUICK REFERENCE — Test Data

| Test | Job Name | Type | Payload | Expected Final Status |
|------|----------|------|---------|----------------------|
| Success | `welcome-email` | IMMEDIATE | `{"to":"alice@ex.com"}` | COMPLETED |
| Failure→DLQ | `failing-job` | IMMEDIATE | `fail` | DEAD_LETTER |
| Delayed | `delayed-reminder` | DELAYED | `{"type":"reminder"}` | COMPLETED (after delay) |
| Scheduled | `scheduled-report` | SCHEDULED | `{"report":"daily"}` | COMPLETED (at time) |
| CRON | `health-check` | CRON (*/15 * * * * *) | `{"check":"db"}` | COMPLETED + child auto-created |
| CRON fail | `failing-cron` | CRON (*/20 * * * * *) | `fail forever` | DEAD_LETTER + child scheduled |
| Batch | via Batch button | BATCH | various | COMPLETED (all share batchId) |
| Paused | `paused-test` | IMMEDIATE | (empty) | Stays QUEUED until resume |

