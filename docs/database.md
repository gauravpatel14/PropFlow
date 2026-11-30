# PropFlow database design

The schema uses InnoDB relationships, integer identifiers, DECIMAL monetary values, UTC timestamps and parameterized JDBC access. Local reporting date ranges use Asia/Kolkata and include both calendar endpoints. The schema and initial statuses live in `backend/src/main/resources`.

```mermaid
erDiagram
    ROLES ||--o{ USERS : defines
    USERS o|--o{ USERS : manages
    USERS ||--o{ SESSIONS : signs_in
    CUSTOMERS ||--o{ LEADS : submits
    LEAD_STATUSES ||--o{ LEADS : classifies
    USERS o|--o{ LEADS : owns
    LEADS ||--o{ LEAD_ASSIGNMENTS : retains
    USERS ||--o{ LEAD_ASSIGNMENTS : receives
    LEADS ||--o{ LEAD_PROPERTIES : links
    PROPERTIES ||--o{ LEAD_PROPERTIES : links
    LEADS ||--o{ FOLLOW_UPS : generates
    LEADS ||--o{ SITE_VISITS : schedules
    PROPERTIES ||--o{ SITE_VISITS : hosts
    USERS ||--o{ FOLLOW_UPS : owns
    USERS ||--o{ SITE_VISITS : owns
    CUSTOMERS ||--o{ COMMUNICATION_LOGS : has
    LEADS o|--o{ COMMUNICATION_LOGS : concerns
    USERS ||--o{ COMMUNICATION_LOGS : records
    LEADS ||--o{ ACTIVITY_LOGS : records
    USERS ||--o{ ACTIVITY_LOGS : performs
    USERS ||--o{ NOTIFICATIONS : receives
    USERS ||--o{ AUDIT_LOGS : performs
```

| Data decision | Implementation |
|---|---|
| Manager assignment | `users.manager_id` stores at most one manager per agent. A manager's access follows the current team. An unassigned agent can still use their own workspace. |
| Lead identity | `leads.customer_id` links every enquiry to a customer. Lead responses derive name, email and phone from the customer. |
| Lead ownership | `leads.agent_id` tracks current ownership. `lead_assignments` preserves the previous agent, new agent, administrator and timestamp. |
| Reassignment | The transaction locks the lead and validates the destination account. It transfers pending and overdue follow-ups and scheduled or rescheduled visits. Completed and cancelled work retains its recorded owner. Activity, audit and notifications are written in the same transaction. |
| Status configuration | Immutable `code` values identify default and converted stages for reporting, even if display names change. Inactive stages remain valid for existing leads. |
| Follow-up status | Overdue is derived from a pending follow-up and its scheduled timestamp. |
| Reminders | A unique notification key identifies the activity, event, recipient and schedule revision. |
| Soft deletion | Active lists and reports exclude soft-deleted parents. Assignment history, audit entries and the underlying dependent rows remain in the database. |
| Authentication | Staff passwords are BCrypt hashes. Each issued JWT points to a revocable session. Deactivation, role changes and password changes revoke the affected sessions. |

Indexes support ownership and team predicates, status and time queries, reminders, email uniqueness and notification pagination. Soft-deleted account email addresses remain reserved for audit identity and record consistency.
