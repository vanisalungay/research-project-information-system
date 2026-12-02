# PRISM — Visual Verification Guide (Local Usability Environment)

**Database:** `rpis_usability` (isolated; never `rpis_db` / `rpis_test`)
**Seed batch:** `rpis-usability-v1`, generated **2026-12-02 00:15:18**
**Backend profile:** `usability` — port **8083**, uploads in `backend/uploads-usability`
**Audience:** a human tester clicking through the running SPA on localhost.

> **Read this first.** Everything below was read back from the seeded database and from the
> application's own source. Nothing here is invented. Counts are exact as of the seed date.
> Do not run the setup or cleanup scripts, and do not confirm any Approve / Reject / Endorse /
> Forward / Release / Delete / Upload dialog while following this guide — they write to the
> seeded database. Section 9 explains how to keep the database intact.

---

## 0. Rules of engagement

| Rule | Why |
| --- | --- |
| Treat every number as an assertion to check, not as decoration | A mismatch is the finding you are looking for |
| Open, filter, search, paginate, download | Read-only |
| Do **not** confirm Approve / Reject / Endorse / Return / Forward / Release / Validate / Submit / Delete / Reset Password | Each writes rows and invalidates later steps |
| Do **not** run `scripts/setup-usability-db.ps1` or `scripts/cleanup-usability-db.ps1` | Drops and rebuilds `rpis_usability` |
| Do **not** start the backend with `RPIS_SEED_USABILITY=true` | Re-seeds the database |
| Use the credentials file, never a password you guessed | All synthetic accounts share one password |

---

## 1. Starting the environment (one time)

### 1.1 Backend

Run **from the `backend/` directory** — `rpis.storage.upload-dir=uploads-usability` is relative
to the working directory, so starting anywhere else puts uploaded files in the wrong place.

```powershell
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=usability
```

Startup guard: the app aborts unless `SELECT current_database()` returns `rpis_usability`.
Leave `RPIS_SEED_USABILITY` **unset** (it defaults to `false`). Expect port **8083**.

### 1.2 Frontend

`npm run dev` at the repo root. The bundled `.env.local` points at **8081**, so for this run it
must target the usability instance:

```
VITE_API_BASE_URL=http://localhost:8083
```

Vite reads `.env.local` only at startup — restart the dev server after changing it, and restore it
to `http://localhost:8081` when you finish. This is the only configuration change the guide asks
for, and it is reversible.

### 1.3 Accounts

`backend/usability-credentials.local.txt` (git-ignored, local-only). Every account uses the single
shared password recorded there. **Do not paste that file into a screenshot, ticket, commit, or
chat.** This guide deliberately repeats emails only.

### 1.4 Install a safety net (read-only)

Before clicking anything, take a compressed dump so an accidental write is recoverable:

```powershell
$env:PGPASSWORD='1234'
& "C:\Program Files\PostgreSQL\18\bin\pg_dump.exe" -h localhost -U postgres -Fc -f C:\temp\rpis_usability-before.pgc rpis_usability
```

A restore is a deliberate, separate decision — the point is to have the option.

---

## 2. Accounts

### 2.1 Usable logins (every one of these signs in successfully)

| # | Role | Email | User ID |
| --- | --- | --- | --- |
| 1 | PROPONENT | `ferdinandnavarro.arevalo@msunaawan.edu.ph` | 129 |
| 1b | PROPONENT | `teresitalacuesta.bacani@msunaawan.edu.ph` | 133 |
| 1c | PROPONENT | `divinaabad.mationg@msunaawan.edu.ph` | 135 |
| 1d | PROPONENT | `gemmarosales.ocampo@msunaawan.edu.ph` | 143 |
| 2 | RPS_ADMIN | `estrellasison.tagalog@msunaawan.edu.ph` | 218 |
| 3 | RPS_STAFF | `isabelbautista.bacani@msunaawan.edu.ph` | 219 |
| 3b | RPS_STAFF | `leandrodimaculangan.espino@msunaawan.edu.ph` | 220 |
| 4 | DEAN (CFMS) | `lalainepanganiban.magtoto@msunaawan.edu.ph` | 213 |
| 4b | DEAN (CELS) | `ninavillamor.sarmiento@msunaawan.edu.ph` | 214 |
| 4c | DEAN (CESS) | `ruelcabrera.arevalo@msunaawan.edu.ph` | 215 |
| 4d | DEAN (CBIT) | `annalizagonzales.elumba@msunaawan.edu.ph` | 216 |
| 4e | DEAN (IDS) | `cristinanavarro.mangubat@msunaawan.edu.ph` | 217 |
| 5 | OVCRIGE | `pascuallacuesta.mationg@msunaawan.edu.ph` | 221 |
| 6 | REC | `salvadorquiamco.umali@msunaawan.edu.ph` | 222 |
| 7 | OVCAF | `arnelabad.balagtas@msunaawan.edu.ph` | 223 |
| 8 | OC | `danilocarino.fajardo@msunaawan.edu.ph` | 224 |

### 2.2 Accounts that deliberately **cannot** log in — check the rejection, do not fix it

10 PENDING proponents (aileenabad.abarca, christiancarino.canlas, erlindahernandez.jabonillo,
ignacioocampo.quimson, lalainetolentino.alcantara, ninabonifacio.cordial, ruelescaner.lagnason,
annalizamagbanua.ramoso, cristinarosales.alonzo, estrellaaguilar.dagohoy — all
`@msunaawan.edu.ph`) must return **HTTP 403 "Your account is pending RII ADMIN approval."**

6 REJECTED proponents (isabeldelacruz.lumbao, leandrojacinto.salazar, pascualpanganiban.ancheta,
salvadorvillamor.dizon, arnelcabrera.magtoto, danilogonzales.sarmiento) must return
**HTTP 403 "Your account registration was rejected."**

Verify this on the login page as a **negative test**, then move on. Do not change any account
status to make them work.

All seeded accounts have `must_change_password = false`, so no password-change wall appears on
first sign-in. `/change-password` is reachable from Profile Settings; **do not** submit it.

---

## 3. Recommended verification order

Follow this order. Each step's expected numbers are in §4.

1. **Negative login tests** (§2.2) — cheapest, no state touched.
2. **RPS Staff (219)** — the widest read-only surface: every queue, every status, monitoring,
   budget, announcements, quarterly reports. If the seed is wrong anywhere, it surfaces here.
3. **RPS Admin (218)** — the account and activity inventories (112 / 124) and the 5 dean rows.
4. **Dean (213 first, then 214)** — per-dean endorsement scoping is the subtlest logic in the seed.
5. **OVCRIGE (221)** — 58-row pipeline and the quarterly master.
6. **Proponent 129** — own-record scoping, then 133 / 135 / 143 for the alternate states.
7. **REC (222)** — dashboard vs assigned list.
8. **OVCAF (223)** — confirms the special-order gate by *absence* (§4.7).
9. **OC (224)** — smallest surface, last.
10. **Status coverage checklist (§5), document checklist (§6), dashboard consistency (§7).**

Do the status and consistency sweeps last: by then you know what each page is supposed to show.

---

## 4. Role-by-role verification

Paths are the router's real URLs (every route is a child of `/`, so no prefix). Sidebar contents
come from `src/components/NavMenu.vue` and are role-filtered.

---

### 4.1 PROPONENT — sign in as `ferdinandnavarro.arevalo@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **My Projects** (`/proposals`),
**My Endorsements** (`/endorsements`), **Notifications** (`/notifications`),
**Proposal Monitoring** (`/proponent-proposal-monitoring`).

**Dashboard**

| Inspect | Expected |
| --- | --- |
| Proposal summary | **2** proposals: `151` / code `001`, *Community-Based Mangrove Rehabilitation in Naawan* → **For OC Approval**; `235` / code `085`, *Youth Leadership Development in Iligan City* → **For OC Approval** |
| Endorsement summary | **2**, both APPROVED: request `141` → letter `END-142-2026` (linked to proposal 151); request `214` → letter `END-215-2026` (linked to 235) |
| Issued letters | those two document codes |
| Active calls preview | up to **5** open calls (IDs 15–19) with deadlines; cards truncate at 5 |
| Unread badge | **1** (3 notifications total on this account) |

**My Projects** (`/proposals`)

- 2 cards, page size 10 → no pagination control beyond page 1.
- Search `Mangrove` → 1 result; clear → 2. Status select narrows to For OC Approval (both).
- "View" opens `/proponent-prop-details/151` and `/proponent-prop-details/235`; verify the detail
  page shows the header fields, summary, budget, personnel and the call it was filed under.
- **No Delete button** appears: delete is offered for DRAFT records only, and this account has
  none. (See 135 below to observe the control without pressing it.)

**My Endorsements** (`/endorsements`)

- 2 rows APPROVED with `END-142-2026` / `END-215-2026` and letter download links.
- Downloading hits `GET /api/files?path=endorsements/...pdf` — expect a real PDF, not a 404.
- Certifications tab (the page's `?tab=certifications` view; `/endorsements/certifications`
  redirects there): records `117` and `184`.
- The "new request" tab (`?tab=new`; `/endorsements/request-endorsement` redirects there) renders
  a form — **do not submit** (creates a new request).

**Notifications** (`/notifications`)

- 3 rows, **1 unread**. Filters render; SSE badge in the sidebar matches.
- Opening a notification marks it read (a write). Acceptable if you note it; otherwise read only
  the list.

**Proposal Monitoring** (`/proponent-proposal-monitoring`)

- Exactly 2 records, both For OC Approval. Search and the detail drawer work; nothing outside this
  proponent's own records is visible (scoping test).

**Cannot be verified from seed alone:** draft creation/submission, document upload, revision
submission, endorsement request submission, draft deletion. All require a write.

**Alternate proponent accounts**

| Account | What it uniquely proves |
| --- | --- |
| `133` | `155` **ENDORSED** + `239` **FOR REVIEW** (two different queues on one dashboard); endorsement `218` is **PENDING with no proposal attached** — the "requested before filing" state; 3 notifications, **2 unread** |
| `135` | `157` **APPROVED** (with SO `SO No. 07, s. 2026`) + `241` **DRAFT** — the only convenient view of the draft card with **Edit/Delete**; *do not press Delete* |
| `143` | `165` **COMPLETED** (with Q1–Q3 2025/2026 QPRs + terminal report) + `249` **DRAFT** — completed-project detail and report history |

---

### 4.2 RPS ADMIN — sign in as `estrellasison.tagalog@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **User Accounts** (`/user-accounts`),
**Dean Role Management** (`/dean-role-management`), **Priority Agendas** (`/priority-agendas`),
**Activity Log** (`/activity-log`).

> This role has **no Notifications item and no Submitted Proposals item**. That is intentional
> (`NavMenu.vue` gives RPS_ADMIN Activity Log in place of Notifications). Do not file it as a bug.

**Dashboard** — total users **112**: APPROVED **96**, PENDING **10**, REJECTED **6**. "Pending
accounts" preview lists the first **5**. Cards, preview rows and the User Accounts totals must
agree.

**User Accounts** — **112** accounts, 10 per page → **12 pages**.

| Control | Expected |
| --- | --- |
| Status pills | APPROVED 96 / PENDING 10 / REJECTED 6 |
| Search | e.g. `lumbao` → 1 rejected row; `magtoto` → dean 213; `arevalo` → proponent 129 + dean 215 |
| Pagination | 12 pages; last page has 2 rows |
| Row actions | Reset Password opens a modal — **close it**; Approve / Reject appear on PENDING rows — **close the dialog** |

**Dean Role Management** — 5 active dean assignments, one per college:
CFMS → ID 213 (Magtoto), CELS → 214 (Sarmiento), CESS → 215 (Arevalo), CBIT → 216 (Elumba),
IDS → 217 (Mangubat). No college has two active deans.

**Priority Agendas** — renders the seeded reference catalog. Viewing is safe; saving is not.

**Activity Log** — **124** entries, every one attributed to user 218 (this admin). Module filter
populates from `/api/activity-logs/modules`; opening an entry loads `/{id}` detail; pagination
walks all 124.

**Cannot be verified from seed alone:** creating/approving/rejecting an account, creating an
announcement, changing a dean assignment. Each needs a write.

---

### 4.3 RPS STAFF — sign in as `isabelbautista.bacani@msunaawan.edu.ph` (220 sees identical data)

Sidebar: **Dashboard** (`/home`), **Submitted Proposals** (`/rps-subproposal`),
**Proposal Announcements** (`/proposal-announcements`), **Notifications** (`/notifications`),
**Budget Processing** (`/budget-processing`), **Proposal Monitoring**
(`/rps-proposal-monitoring`), **Quarterly Reports** (`/rps-quarterly-reports`).

**Dashboard** — revision requests **10** (RETURNED_TO_RPS 6 + RPS_RETURNED 4), endorsed proposals
**78**, budget records **28**, awaiting action **18** (FOR REVIEW), announcements **20**.

**Submitted Proposals** — four buttons:

| Button | Expected |
| --- | --- |
| All Submitted | **28** rows (FOR REVIEW 18, REVISION 4, RETURNED_TO_RPS 6) — server-side search, sort, 10 per page → 3 pages |
| Revision Requests | tab "Awaiting RPS Review" **0**, tab "Forwarded to Proponent" **4** (RPS_RETURNED 173/023, 180/030, 197/047, 208/058) |
| Endorsed Proposals | **78** rows (ENDORSED 14, UNDER_REVIEW 14, REC_APPROVED 10, FOR_OVCAF_APPROVAL 10, FOR_OC_APPROVAL 10, APPROVED 20) |
| Rejected Proposals | **9** — chips ALL 9; REJECTED **3** (182/032, 224/074, 279/129); RETURNED **6** (RETURNED_TO_RPS list above). The two chips are not the same list; RETURNED rows carry `return_kind = REJECTION` |

**Proposal Announcements** — **20** cards. On **2026-12-02**: 11–14 **Closed** (ended), 15–19
**Open**, 20 **Draft** (dates 2026-12-22 → 2027-04-01). Draft is a stored status: it always renders
"Draft" whatever its dates. Only an **ACTIVE** call derives its label from the date window —
**Scheduled** when the start date is still in the future, **Open** inside the window, **Closed** once
past the end date — so a Scheduled card becomes Open on its start date; re-check after that date
instead of filing a bug.
Create/Edit/Activate/Close controls are write actions — open, do not confirm.

**Budget Processing** — **28** rows: APPROVED **20**, READY_FOR_RELEASE **8**; chips for RELEASED
and RETURNED return **0**. Empty is correct for the seed.

**Proposal Monitoring** — **138** cards = **14 pages** (10 per page; 8 on the last). DRAFT records
(12) are excluded by design. Filters:

| Office filter | Rows |
| --- | --- |
| All offices | 138 |
| Proponent | 8 |
| RPS | 30 |
| OVCRIGE | 24 |
| REC | 14 |
| OC | 10 |
| OVCAF | 18 |
| Ongoing Implementation | 20 |
| Completed | 14 |
| Implementation | **0** |

| Status filter | Rows |
| --- | --- |
| FOR REVIEW | 18 |
| ENDORSED | 14 |
| UNDER_REVIEW | 14 |
| APPROVED | 20 |
| COMPLETED | 14 |
| RPS_RETURNED | 4 |
| REJECTED | 3 |
| READY_FOR_RELEASE | 8 |
| RELEASED | **0** |

Two sub-cases to expect, not to report as defects: `PENDING_REVISION` (3) and `RETURNED_TO_RPS` (6)
are not in the office map, so they land in the default **RPS** bucket; `Implementation` and
`RELEASED` legitimately return nothing. "Clear filters" restores 138.

**Quarterly Reports** — **34** eligible projects (APPROVED 20 + COMPLETED 14), same master as
OVCRIGE/OVCAF. All 34 have at least one QPR; the 20 APPROVED projects have no terminal report (not
yet completed) while the 14 COMPLETED ones have QPRs + a terminal report.

**Notifications** — **0** → the empty state, not an error. Seeded notifications go to deans,
OVCRIGE and some proponents.

**Cannot be verified from seed alone:** endorse, return-for-revision, forward-to-proponent, budget
release. All write.

---

### 4.4 DEAN — five accounts, one dashboard each

Sidebar: **Dashboard** only (`/home`). The endorsement queue is reached from the dashboard (stat cards and
"View all" → `/dean-requests`; a row → `/dean-requests/:id`).

| Dean | Stat cards: PENDING / APPROVED / REJECTED | All pending records (request id → reference) |
| --- | --- | --- |
| 213 CFMS Magtoto | **8 / 18 / 2** | 189 → END-190, 198 → END-199, 206 → END-207, 218 → END-219, 231 → END-232, 260 → END-261, 264 → END-265, 278 → END-279 |
| 214 CELS Sarmiento | **3 / 24 / 0** | 223 → END-224, 237 → END-238, 256 → END-257 |
| 215 CESS Arevalo | **3 / 24 / 0** | 224 → END-225, 247 → END-248, 257 → END-258 |
| 216 CBIT Elumba | **3 / 24 / 0** | 169 → END-170, 248 → END-249, 275 → END-276 |
| 217 IDS Mangubat | **5 / 26 / 0** | 179 → END-180, 183 → END-184, 249 → END-250, 276 → END-277, 277 → END-278 |

Verify on each:

- The three stat numbers equal the row counts in the corresponding queue; the sidebar badge equals
  the PENDING count.
- "Recent decisions" shows the first **5** non-pending endorsements, newest first.
- The queue is **scoped to that dean**: CFMS never shows CELS/CESS/CBIT/IDS requests. This is the
  single most important assertion on this page.
- Only dean 213 has REJECTED rows: `279` (END-280) and `280` (END-281) — check the reason text
  renders.
- Approved rows expose the generated letter, e.g. dean 213 → `145` (END-146, proposal **155**,
  *Coral Reef Restoration Assessment in Tubod*), `155` (END-156-2025, proposal **165**,
  *Household Rainwater Harvesting in Tubod*). Dean 214 → `141` (END-142, proposal **151**).
- **Reference numbers are one higher than the request id** (`141`↔`END-142`). That is the seed's
  numbering, not an off-by-one bug — say so in your notes so the next reviewer does not chase it.
  Likewise `224` is simultaneously an endorsement request (dean 215's queue), a proposal
  (REJECTED) and a user (the OC account). Always read the label next to the number.
- Approve / Reject buttons open the decision form — open it, read it, **cancel**.

**Cannot be verified from seed alone:** approving (letter issuance + signature stamping),
rejecting with a reason, letter regeneration. All write. Signatures exist only on deans 213–217, so
only these five accounts can produce a signed letter.

---

### 4.5 OVCRIGE — sign in as `pascuallacuesta.mationg@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **Endorsed Proposals** (`/endorsed-proposals`),
**Quarterly Reports** (`/ovc-quarterly-reports`), **Notifications** (`/notifications`).

**Dashboard** — cards: endorsed **14**, under review **14**, REC approved **10**, for revision
**4** (REVISION 4; REC_REVISION 0). The pipeline table below the cards holds **58** rows.

**Endorsed Proposals** — **58** rows, 10 per page → **6 pages**. Rows = ENDORSED 14 + UNDER_REVIEW
14 + REC_APPROVED 10 + FOR_OVCAF_APPROVAL 10 + FOR_OC_APPROVAL 10. Status filter offers exactly
those six states (plus All); `OVC_APPROVED` is an allowed value with **0** rows. Program filter is
built from the loaded records (not a hardcoded list) — opening it should show real program names.
Search matches title / leader / code. "View" opens the review page (`/review-prop/:id`) — its
submit is a write.

Concrete pipeline samples: ENDORSED `155/005`, `164/014`, `299/149`; UNDER_REVIEW `154/004`;
REC_APPROVED `161/011`; FOR_OVCAF_APPROVAL `153/003`; FOR_OC_APPROVAL `151/001`.

**Quarterly Reports** — **34** projects, identical to the RPS view. 20 have QPRs only; 14 have QPRs
plus terminal reports.

**Notifications** — **14** unread, all `PROJECT_COMPLETION`. Opening them marks read — note that
this is the one place where "just reading" changes state.

**Cannot be verified from seed alone:** endorsing forward, assigning reviewers
(`/assign-reviewer/:id`) and returning for revision — all writes. `/submit-proposals` is reachable
but is a proponent-style submission form; do not submit.

---

### 4.6 REC — sign in as `salvadorquiamco.umali@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **Assigned Proposals** (`/assigned-proposals`),
**Notifications** (`/notifications`).

**Dashboard** — submitted **24**, completed reviews **10**, pending evaluation **14**. The table
lists all 24 in the REC pipeline — UNDER_REVIEW 14 + REC_APPROVED 10 — and is **not** user-scoped
(there is a single REC account, so this is invisible here, but note it in your findings; it becomes
a real issue with more than one REC).

**Assigned Proposals** — **24** rows, 10 per page → 3 pages. Status filter: UNDER_REVIEW 14,
REC_APPROVED 10, REC_REJECTED 0, REC_REVISION 0. Concrete: `154/004`, `172/022` (under review),
`161/011`, `216/066` (REC approved).

**Notifications** — **0**, empty state.

**Cannot be verified from seed alone:** assigning a reviewer (`/assign-reviewer/:id`), submitting a
review decision (`/review-form/:id`), meeting scheduling, rejection and return-to-revision.

---

### 4.7 OVCAF — sign in as `arnelabad.balagtas@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **Notifications** (`/notifications`), **Proposals**
(`/ovcaf/proposals`), **Quarterly Reports** (`/ovcaf/quarterly-reports`).

**Dashboard** — three stat cards read **0 / 0 / 28**. The 28 is the inbox preview.

**Proposals** (`/ovcaf/proposals`) — **28** rows, 10 per page → **3 pages**: APPROVED **20** +
READY_FOR_RELEASE **8**. Status filter: APPROVED 20, READY_FOR_RELEASE 8, FOR_OVCAF_APPROVAL **0**,
RELEASED **0**. Row → `/ovcaf/proposals/:id` (read-only detail); the decision page
`/ovcaf/validate/:id` is a write.

**Why 10 proposals are missing — expected, not a defect.** The inbox only shows proposals that
completed OC approval, which the service defines as *having a special order uploaded*
(`hasCompletedOcApproval` → `so_number` + `so_uploaded_at`). The seed left all 10
FOR_OVCAF_APPROVAL records (153/003, 195/045, 200/050, 212/062, 213/063, 214/064, 236/086,
242/092, 282/132, 292/142) without a special order, so they are correctly hidden. **This means the
OVCAF validation workflow itself cannot be exercised with this seed** — do not upload an SO to make
it appear; that is a data write and it invalidates the seed. Record the gap instead.

**Quarterly Reports** — **34** projects, same master.

**Cannot be verified from seed alone:** financial validation, approval, release (all gated behind
the SO condition above), and the FOR_OVCAF_APPROVAL queue state.

---

### 4.8 OC — sign in as `danilocarino.fajardo@msunaawan.edu.ph`

Sidebar: **Dashboard** (`/home`), **Notifications** (`/notifications`).

**Dashboard** — pending **10**, approved **38**, sent to OVCAF **10**.

- The pending list is exactly the ten FOR_OC_APPROVAL proposals: `151/001`, `170/020`, `171/021`,
  `186/036`, `193/043`, `235/085`, `251/101`, `257/107`, `265/115`, `277/127`.
- "View all" uses `?view=all` on the same route — verify the toggle round-trips and the list grows
  to the full set rather than duplicating rows.
- Clicking a row's approval action navigates to `/oc/final-approval/:id` — **do not submit** there.
- `/oc/final-approval/151` is the best page to inspect for layout, because 151 is also the record
  the proponent 129 and dean 214 queues point at; the same proposal therefore shows a consistent
  title and code in three different roles.

**Notifications** — **0**, empty state.

**Cannot be verified from seed alone:** final approval and forward-to-OVCAF.

---

## 5. Status coverage checklist

All 15 statuses present in the seed, with a concrete record to open for each. Tick only after the
page used by that role actually renders the record with the right label.

| # | Status | Proposal | Code | Title (abbreviated) | Where it is observable |
| --- | --- | --- | --- | --- | --- |
| 1 | DRAFT | 166 | 016 | Coastal Erosion Vulnerability Mapping in Iligan City (CELS) | Proponent 135 → 241, 143 → 249 (not in monitoring) |
| 2 | FOR REVIEW | 183 | 033 | Fisheries Value Chain Analysis in Manticao (CBIT) | RPS Submitted Proposals → All Submitted |
| 3 | ENDORSED | 155 | 005 | Coral Reef Restoration Assessment in Tubod (CFMS) | RPS Endorsed tab, OVCRIGE pipeline |
| 4 | UNDER_REVIEW | 154 | 004 | Small-Scale Tilapia Hatchery in Libertad (IDS) | REC dashboard, OVCRIGE |
| 5 | REC_APPROVED | 161 | 011 | Barangay Solid Waste Reduction Program in Naawan (CELS) | REC dashboard, OVCRIGE |
| 6 | FOR_OVCAF_APPROVAL | 153 | 003 | Coastal Water Quality Monitoring in Manticao (CBIT) | RPS Endorsed tab, OVCRIGE (hidden in OVCAF inbox — §4.7) |
| 7 | FOR_OC_APPROVAL | 151 | 001 | Community-Based Mangrove Rehabilitation in Naawan (CELS) | OC dashboard, OVCRIGE |
| 8 | APPROVED | 157 | 007 | Milkfish Pond Productivity Study in Ozamiz City (CESS) | Budget Processing, Quarterly Reports, monitoring |
| 9 | READY_FOR_RELEASE | 168 | 018 | Environmental Education Module Development in Valencia (CBIT) | Budget Processing |
| 10 | RELEASED | — | — | *no seeded row* | Budget Processing chip → 0; monitoring filter → 0 (assert emptiness) |
| 11 | COMPLETED | 165 | 015 | Household Rainwater Harvesting in Tubod (CFMS) | monitoring "Completed" office; terminal report |
| 12 | REJECTED | 182 | 032 | Climate-Resilient Crop Calendar in Initao (CESS) | Rejected Proposals → REJECTED chip |
| 13 | RETURNED_TO_RPS | 152 | 002 | Seaweed Nursery Establishment in Initao (CESS) | Rejected Proposals → RETURNED chip; Dean 218 queue |
| 14 | RPS_RETURNED | 173 | 023 | Student Research Mentoring Program in Manticao (CBIT) | Revision Requests → "Forwarded to Proponent" |
| 15 | REVISION | 160 | 010 | Marine Protected Area Governance Review in Maramag (CFMS) | All Submitted; OVCRIGE revision stat (4) |
| — | PENDING_REVISION | 162 | 012 | River Water Quality Profiling in Initao (CESS) | monitoring, default RPS bucket (no dedicated filter) |

Full status totals for reconciliation: APPROVED 20, COMPLETED 14, DRAFT 12, ENDORSED 14, FOR REVIEW
18, FOR_OC_APPROVAL 10, FOR_OVCAF_APPROVAL 10, PENDING_REVISION 3, READY_FOR_RELEASE 8,
REC_APPROVED 10, REJECTED 3, RETURNED_TO_RPS 6, REVISION 4, RPS_RETURNED 4, UNDER_REVIEW 14 — total
**150**.

---

## 6. Document verification checklist

**263 files** are registered to the seed batch. All are served by `GET /api/files?path=<path>`.

| Kind | Count | Where to verify | Sample |
| --- | --- | --- | --- |
| Endorsement letters | **116** | Proponent → My Endorsements "View letter"; Dean → approved row | request 141 → `END-MSUN-ORPS-END-142-2026`, `endorsements/…-endorsement-letter.pdf` |
| Report documents | **100** (86 workplans + 14 terminal) | Proponent report history; Quarterly Reports → report detail | proposal 157 reports `87` (Q1 2026), `88` (Q2 2026); proposal 165 reports `93`, `94`, `95` + terminal `96` |
| Special orders | **42** (one per APPROVED/COMPLETED/READY_FOR_RELEASE project) | Proposal detail / budget views | 157 → `SO No. 07, s. 2026`; 165 → `SO No. 15, s. 2026`; 168 → `SO No. 18, s. 2026` |
| Dean signatures | **5** (213–217 only) | Settings/letter preview for those five deans | `submitted-by-signatures/…_signature.png` |

Checks:

1. Every letter link returns a PDF, not an error page, and the filename matches `endorsement-letter.pdf`.
2. A proposal with no special order (any FOR_OVCAF_APPROVAL record) shows **no** SO — do not expect one.
3. COMPLETED proposals show a terminal report **in addition to** three QPRs; APPROVED proposals show QPRs and **no** terminal report.
4. Only the five dean accounts have a signature image; other roles' letter previews should not invent one.
5. Report `id`s are not the same as proposal `id`s — when comparing a screen to §4, compare titles and codes, not numbers.

---

## 7. Dashboard / statistics consistency checklist

Every pair below should agree when you open them back-to-back.

| Domain | Expected | Pages that must agree |
| --- | --- | --- |
| Total proposals | **150** (DRAFT 12 excluded from RPS monitoring → 138 visible) | monitoring footer, RPS/OVCRIGE/OVCAF/OC lists |
| Accounts | **112** (proponents 100: 84 approved / 10 pending / 6 rejected; 12 staff) | RPS Admin dashboard, User Accounts |
| Endorsements | **140** = APPROVED 116 / PENDING 22 / REJECTED 2 | dean cards summed = 22 / 116 / 2 |
| Letters | **116** (one per approved endorsement) | My Endorsements, dean approved rows |
| Reviews | **242** | REC "completed reviews" is a dashboard statistic, not the 242 |
| OVCAF validations | **52**, all `APPROVED_ENDORSED` | OVCAF views |
| Reports | **86** records (72 QPR + 14 terminal), all SUBMITTED | Quarterly Reports master (34 projects) |
| Notifications | **291** total; deans 213–217 = 18/24/24/24/26 (all read); OVCRIGE 14 unread; proposers 129–137, 152, 168, 169 = 3–4 each | sidebar badge, `/notifications` |
| Activity log | **124**, all by 218 | RPS Admin only |
| Calls | **20** (5 open, 4 closed, 1 draft on 2026-12-02) | announcement pages |
| Deans | **5** active, one per college | Dean Role Management, five dean logins |

Cross-role identity test: proposal **151** must read *Community-Based Mangrove Rehabilitation in
Naawan*, code `001`, status For OC Approval, wherever it appears (proponent 129's dashboard set, the
RPS monitoring card, the OVCRIGE pipeline, the OC pending list, dean 214's approved endorsement
`141`). A mismatch across those five views is a real defect.

---

## 8. Nonfunctional, mock, hardcoded or unsupported — do not report as broken

These exist in the UI but are not backed by seeded/real behaviour. Note them in the report as
*tooling limitations*, not data bugs.

| Location | What it is |
| --- | --- |
| `RpsBudgetRelease.vue` | Local/hardcoded release screen — not the real budget service |
| `OcDetailedProposal.vue` | Static 2024 sample content |
| `Notification.vue` settings | Stub — preferences are not persisted |
| Login page "quick login" buttons | Demo shortcuts, not seeded accounts |
| `/test-backend` (`BackendTest.vue`) | Developer connectivity page |
| `RpsAdminVerification.vue` | Hardcoded avatar "DMS", role "Faculty", empty document list |
| OVCRIGE / OVCAF / OC dashboards | Some loaders swallow errors, so a failed fetch looks like "no data" — check the browser network tab before believing an empty list |
| `ProponentProposalMonitoring.vue` | Clicking an upload area opens a dead modal path |
| `RecReviewForm.vue` | Breadcrumb hardcodes "- 2024" |
| `RecDashboard.vue` table | Lists all REC-pipeline proposals, not the signed-in reviewer's |
| `/oc-notification`, `/ovcaf-notification` "view all" | Point at notification routes that are not part of the desktop sidebar flow — verify by URL, don't assume a page |

Also **not seeded**: `RELEASED` proposals, `REC_REJECTED` / `REC_REVISION` / `OVC_APPROVED` states,
completed OVCAF validations beyond the 52 approved rows, OVCAF-approval special orders, and audit
activity by anyone other than user 218.

---

## 9. Keeping the seeded database intact

1. **Never** run `scripts/setup-usability-db.ps1` or `scripts/cleanup-usability-db.ps1` during
   verification; both rebuild or drop `rpis_usability`.
2. Start the backend with the `usability` profile and **without** `RPIS_SEED_USABILITY`. The
   `DatabaseTargetGuard` refuses any other database name, which is your protection, not a nuisance.
3. Never confirm a decision dialog. If you need to see a form, open it and press Cancel.
4. Avoid opening notifications you intend to re-count (opening marks read), and avoid submitting
   any form. If you do, note the record and expected count so the discrepancy is explainable.
5. Read-only re-validation at any time (does not write):

   ```powershell
   $env:PGPASSWORD='1234'
   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h localhost -p 5432 -U postgres -d rpis_usability -v ON_ERROR_STOP=1 -f scripts/validate-usability-seed.sql
   ```

6. Restore from the dump in §1.4 only as a deliberate decision, never automatically.
7. If the app starts on the wrong port, stop and check `VITE_API_BASE_URL` before clicking — a
   frontend pointed at the dev backend on 8081 would show the real project data instead of the seed.

---

## 10. Known gaps this seed cannot cover

- **PENDING/REJECTED proponents cannot sign in** (16 accounts). The rejection messages are the test.
- **OVCAF validation cannot be exercised**: all 10 FOR_OVCAF_APPROVAL proposals lack a special
  order, so the inbox correctly shows 0 pending.
- **No RELEASED proposal**, so release-related screens, chips and monitoring filters are empty by design.
- **Notifications exist only for deans, OVCRIGE and ~12 proponents.** RPS Admin, both RPS Staff,
  REC, OVCAF and OC see empty notification pages.
- **Reports exist only for APPROVED/COMPLETED projects.** FOR_OVCAF_APPROVAL and
  READY_FOR_RELEASE projects have no QPR by design.
- **Signatures only on deans 213–217.**
- **Calls are date-dependent.** As of 2026-12-02: 15–19 open, 11–14 closed, 20 scheduled. After
  2027-01-16 the "open" count starts dropping; re-derive expectations from the card dates rather
  than this table.
- **Every write path** (create, submit, approve, reject, endorse, forward, release, validate,
  upload, delete, password change) is untested by design — the seed is for observation.
