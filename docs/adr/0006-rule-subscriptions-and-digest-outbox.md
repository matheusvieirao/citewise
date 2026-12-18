# ADR 0006: Rule subscriptions, trigger/visible flags, and the digest outbox

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

The brief separates three questions: which rules run (analysis profiles), who
is notified (audience), and how a notification is delivered (channel). Profiles
already decide which rules can produce findings. Stage 6 adds an audience layer
whose two flags have different, independent jobs:

- `trigger`: a finding of this rule code causes an e-mail;
- `visible`: findings of this rule code appear in an e-mail, if one is sent.

E-mail must go through an outbox as one digest per document per recipient
group. Local delivery must use Mailpit as a fake SMTP server, never a real
recipient.

## Decision

### Audience data is separate from profiles and findings

`recipient_groups` stores a unique name and e-mail address. A
`notification_subscriptions` row links one recipient group to one `RuleCode`
with `trigger_email` and `visible` booleans; the pair is unique. Creating a
subscription never changes a profile, and a profile never references a
recipient. A rule that a profile disables produces no finding, so its
subscription can neither trigger nor add visible content. A profile rule that
runs still needs a subscription to notify anyone.

`ADMIN` manages groups (`GET`, `POST`, `PUT`) and subscriptions (`GET`, `POST`,
`PUT`, `DELETE`) under `/api/v1/admin/**`. The existing deny-by-default matrix
therefore protects them. Groups are intentionally not deletable in this stage
because outbox rows reference them; a group can be renamed, its address changed,
or individual subscriptions removed. Validation normalizes e-mail addresses to
lowercase and rejects unknown rule codes and duplicate group/rule pairs.

### Truth table for one subscription

| `trigger` | `visible` | Effect when the rule has a finding |
| --- | --- | --- |
| true | true | Starts the group digest **and** includes the finding. |
| true | false | Starts the group digest but omits every detail of this finding. |
| false | true | Does not start a digest by itself; includes the finding if another subscription in the same group triggers. |
| false | false | No effect. |

Evaluation runs per recipient group over the completed review's findings:

1. If any subscription with `trigger=true` has at least one finding, that group
   gets one digest (not one per rule or finding).
2. The e-mail body includes exactly the findings whose rule codes have a
   `visible=true` subscription in that group. A visible subscription does not
   have to trigger the e-mail; trigger findings without `visible=true` are
   omitted. If no finding is visible, the body says that no findings are visible
   to the group and contains no hidden rule code or excerpt.
3. No trigger match means no e-mail, even when `visible=true` subscriptions
   exist. A review with no findings sends nothing.

All groups are independent. Two groups with the same flags receive separate
digests to their own addresses. One group with several triggering rules still
receives one digest for that document.

### The outbox is part of the completion transaction

When the synchronous `WEB` review completes, or when `DocumentJobWorker` marks
a BATCH review `COMPLETED`, a `NotificationDigestEnqueuer` evaluates the
subscriptions inside that same transaction. For each triggered group it inserts
one `notification_outbox` row. The table has
`UNIQUE(document_id, recipient_group_id)`, so the same document can never have
two queued digests for one group. A failed or dead-lettered BATCH attempt
creates no row. If enqueueing raises, the surrounding completion transaction
rolls back rather than committing a review without its promised notification.

The row snapshots recipient address, group name, subject, body, attempt count,
maximum attempts, and delivery state (`PENDING`, `SENT`, `FAILED`). The body
contains document metadata and only the group-visible findings (code, severity,
message, already-masked excerpt, and suggestions) — never raw source text,
hidden finding details, tax ids, or person names. It is built once; later
subscription or group edits affect future reviews and do not rewrite queued or
sent digests.

### Dispatcher: row lock, SMTP, bounded retries

The `@Scheduled` dispatcher runs every two seconds by default (sharing the
`citewise.scheduling.enabled` gate with the BATCH workers; tests disable the
gate and call the dispatcher directly). Each call locks one due `PENDING` row
with `SELECT ... FOR UPDATE SKIP LOCKED`, increments its attempt counter, sends
through a `MailGateway`, and commits the outcome. The concrete gateway uses
Spring's `JavaMailSender` with the SMTP settings (Mailpit maps port `1025` in
Compose). Success sets `SENT` and `sent_at`, clears error fields, and logs only
the outbox/document identifiers. An SMTP exception sets error class/message and
schedules exponential backoff: 2 seconds initially, doubled each attempt, capped
at one minute; after the fifth attempt the row is `FAILED`. Configuration is
validated at startup for the fictional sender address and the notification
timings. The dispatcher is safe across instances through the PostgreSQL lock.

Delivery is **at least once**, not exactly once: SMTP has no transactional
handshake with PostgreSQL. A crash after the server accepted a message but
before the status commit can cause a resend. No read receipts, bounce handling,
open tracking, or admin retry endpoint for failed e-mails exists. This is
acceptable for the fake SMTP portfolio setup and should be revisited for a real
mail provider.

### Mailpit is local infrastructure, not production

`docker-compose.yml` adds `axllent/mailpit:v1.35.1` with SMTP on `1025` and the
web UI on `8025`. The application's Spring Mail host/port default to localhost
`1025` and are overridable with `SPRING_MAIL_HOST`/`SPRING_MAIL_PORT`. Mailpit
is a fake local inbox with no persistent mail storage. Production delivery,
bounces, templates, and provider secrets are outside Stage 6. The default sender
`no-reply@citewise.example.invalid` is fictional. No real messages are sent in
tests or local validation.

## Trade-offs and limitations

- E-mail is plain text with a neutral subject (`Citewise digest: <type> <id>`);
  there is no HTML template, unsubscribe link, localization, or per-user
  preference UI. Recipient groups are email addresses plus a name, not user
  accounts.
- Recipient groups cannot be deleted and queued/sent/failed outbox rows are not
  pruned. A group update does not retroactively change a queued digest because
  the row is a deliberate snapshot.
- The only channel implemented is SMTP e-mail. Adding a channel later would
  introduce a channel abstraction and per-channel delivery fields; do not put
  channel choices in analysis profiles.
- If Mailpit or SMTP is unavailable, the row retries with backoff and eventually
  becomes `FAILED`; there is no admin API to inspect or replay it (operators
  query PostgreSQL). Alerting and dead-letter operations for e-mail are future
  work.

## Verification

`NotificationSubscriptionAdminIntegrationTest` covers group/subscription CRUD,
validation, conflicts, and ADMIN access. `NotificationDigestMatrixIntegrationTest`
covers the four flag combinations, one digest per group for multiple trigger
rules, hidden findings absent from the body, visible-only inclusion in a mixed
group, no trigger means no row, BATCH completion enqueues and failed BATCH does
not, profile-disabled rules do not run or notify, and an SMTP failure schedules
one retry then sends once. Mail bodies assert masked excerpts and before/after
source non-disclosure. The live Compose + Mailpit smoke is recorded in the
Stage 6 report.
