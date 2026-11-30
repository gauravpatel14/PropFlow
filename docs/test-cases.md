# Software test cases

| Check | Input or action | Expected result |
|---|---|---|
| Valid login | Active account and correct credentials | JWT and staff profile |
| Login rejection | Bad password, inactive account, missing or expired token | HTTP 401 |
| Access control | Agent or manager requests an unassigned or out-of-team lead | HTTP 404 |
| Manager edit | Sales manager tries to update lead status or schedule work | HTTP 403 |
| Manual assignment | Admin selects an active sales agent | Lead ownership, assignment history, notification and audit update together |
| Reassignment | Reassign a lead with pending, completed and cancelled follow-ups and scheduled and completed visits | Open work transfers. Historical work retains its owner. Team lead visibility changes. |
| Monetary limits | Zero property price, three decimal places, excessive amount or reversed budgets | HTTP 400 |
| Phone equivalence | Ten-digit Indian number, international number, or nine-digit local number | First two are accepted. The nine-digit number is rejected. |
| Scheduling | Future schedule or past schedule submitted as a new activity | Future accepted. Past rejected. |
| Configurable stages | Inactivate a stage and try to assign it | Existing leads retain the stage. Update is rejected. |
| Reports | Filter conversions by agent, source, status and date | Counts and conversion rate match scoped data |
| Soft delete | Admin removes a lead | It disappears from active lists and counts. Its audit record remains. |
| Session revocation | Logout or account deactivation with a previously issued JWT | Subsequent protected calls return HTTP 401 |
| Responsive behavior | Use desktop, tablet and 375px mobile widths | Navigation, forms and tables remain usable |
| Keyboard navigation | Tab through login, navigation and record dialogs, then close a dialog using Escape | Controls receive visible focus and the dialog closes |

The JUnit suite covers field validation boundaries. The Node smoke test covers a MySQL-backed workflow across three staff roles. Responsive and keyboard checks can be run from a browser against the same local instance.
