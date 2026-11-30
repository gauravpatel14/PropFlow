# PropFlow system design

## Software requirements specification

The attached PropFlow PRD is the requirements baseline. The application provides staff login, role-scoped dashboards, user administration, customer records, manual lead assignment and configurable statuses. It also provides follow-ups, communication history, property listings, site visits, internal notifications, audit history and sales reports. Leads belong to customers and can be linked to multiple properties. Authentication and record authorization run on every protected server request.

AngularJS routes and workspace controls communicate with Spring MVC controllers over same-origin REST. Services enforce workflow and scope, and the DAO applies parameterized SQL to MySQL through JdbcTemplate. The documented target for common requests is two seconds under the expected academic test load. The interface supports keyboard access and desktop, tablet and mobile layouts. Functional and non-functional acceptance cases are in [test cases](test-cases.md).

## DFD Level 0

```mermaid
flowchart LR
    Admin[Administrator] <-->|Configuration, assignments and reports| CRM((PropFlow CRM))
    Manager[Sales manager] <-->|Team enquiries, activities and reports| CRM
    Agent[Sales agent] <-->|Assigned enquiries, outcomes and reminders| CRM
```

## DFD Level 1

```mermaid
flowchart LR
    Staff[Staff] -->|Credentials or session| Login((Authenticate staff))
    Login <-->|Staff and sessions| Accounts[(Account data)]
    Staff -->|Scoped requests| Records((Manage CRM records))
    Login -->|Identity and role| Records
    Records <-->|Customers, leads and activities| Sales[(CRM data)]
    Records -->|Assignment, status and audit events| Events[(History and notifications)]
    Sales -->|Schedules| Reminders((Generate reminders))
    Reminders --> Events
    Staff -->|Filters| Reports((Read dashboards and reports))
    Login -->|Identity and role| Reports
    Sales --> Reports
    Reports -->|Scoped metrics| Staff
    Events -->|Notifications and history| Staff
```

## Use cases

```mermaid
flowchart LR
    A[Administrator] --> Assign([Create and assign leads])
    A --> Staff([Manage staff and teams])
    A --> Config([Manage properties and lead statuses])
    A --> Audit([Review audit history])
    M[Sales manager] --> Team([Review team leads and activities])
    S[Sales agent] --> Lead([Maintain assigned leads])
    S --> Schedule([Schedule visits and follow-ups])
    S --> Record([Record customer interactions])
    A & M & S --> Report([View scoped reports and notifications])
```

## Lead assignment sequence

```mermaid
sequenceDiagram
    actor Admin
    participant UI as AngularJS
    participant API as Spring API
    participant DB as MySQL
    Admin->>UI: Select an active sales agent
    UI->>API: PATCH lead assignment with JWT
    API->>DB: Validate session and administrator role
    API->>DB: Begin transaction and lock lead
    API->>DB: Validate agent, update ownership and transfer open work
    API->>DB: Insert assignment, notification, activity and audit records
    DB-->>API: Commit
    API-->>UI: 204 No Content
    UI->>API: Refresh scoped lead list
```

## Work breakdown structure and PERT–CPM

The academic baseline uses 40 working days and a team of three. The UI precedes backend implementation in the execution sequence requested for this workspace.

| ID | Work package | Depends on | Planned working days | Earliest start | Earliest finish |
|---|---|---|---:|---:|---:|
| A | Requirements and permission decisions | — | 5 | 0 | 5 |
| B | UI shell, screens and workflows | A | 8 | 5 | 13 |
| C | MySQL design and REST contract | B | 4 | 13 | 17 |
| D | Backend services and data access | C | 10 | 17 | 27 |
| E | UI and API integration, system and acceptance tests | D | 8 | 27 | 35 |
| F | Documentation and deployment preparation | E | 5 | 35 | 40 |

```mermaid
flowchart LR
    A["A · Requirements · 5d"] --> B["B · UI · 8d"] --> C["C · Schema and API · 4d"] --> D["D · Backend · 10d"] --> E["E · Integration and QA · 8d"] --> F["F · Delivery · 5d"]
```

All six packages are on the 40-day critical path in this single-sequence plan. Three-point duration estimates were unavailable, so the chart uses the planned duration for each package.

## Gantt chart

```mermaid
gantt
    title Illustrative 40-working-day schedule
    dateFormat YYYY-MM-DD
    excludes weekends
    Requirements                :a, 2026-11-30, 5d
    UI workflows                :b, after a, 8d
    Database and API design     :c, after b, 4d
    Backend logic               :d, after c, 10d
    Integration and QA          :e, after d, 8d
    Documentation and delivery  :f, after e, 5d
```

## COCOMO II application composition estimate

The PRD provides 31 object points and productivity of 5.5 object points per person-month. Assuming 0% reuse for the academic estimate, effort is 31 ÷ 5.5 = 5.64 person-months. At 20 working days per person-month, this is approximately 113 person-days or 37.6 working days for three people. The academic baseline budgets ₹56,500 over 40 working days.

## Earned value analysis

The budget at completion is ₹56,500. A linear planning example at day 20 gives planned value of ₹28,250. At a hypothetical 45% verified completion and ₹30,000 actual cost, earned value is ₹25,425, schedule variance is −₹2,825, cost variance is −₹4,575, SPI is 0.90 and CPI is 0.85. These figures illustrate the calculation. Actual performance requires accepted completion per work package and recorded costs.

## Risk information sheet

| Risk | Trigger | Impact | Response |
|---|---|---|---|
| Unauthorized record access | A cross-team or cross-agent request succeeds | High | Apply ownership predicates and test all roles |
| Inconsistent lead reassignment | An open task stays with the previous agent | High | Lock and transfer the lead and activities in one transaction |
| Incorrect report counts | Report totals differ from scoped source data | Medium | Compare expected fixture counts with API responses |
| Data loss | Restore verification fails or backups are missing | High | Back up and test restoration in a separate database |
| AngularJS dependency | A browser or dependency change breaks the UI | Medium | Pin dependencies and include browser checks before a release |
| Schedule delay | A critical-path package misses its planned finish | Medium | Track acceptance against the package schedule |
