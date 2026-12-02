# Local usability testing environment

A fully populated, isolated copy of PRISM for usability sessions. It runs on its own
database (`rpis_usability`), its own port (`8083`), and its own upload folder
(`uploads-usability`). Nothing in this flow reads or writes `rpis_db` or `rpis_test`.

All of the people, proposals, documents and accounts it contains are synthetic. They are
generated locally from fixed name pools; they are not real students, faculty or staff.

---

## 1. Prepare the database (once)

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup-usability-db.ps1
```

This copies the schema of `rpis_db` and the reference catalogs (`proposal_statuses`,
`cooperating_agencies`, `priority_agenda_sets`, `priority_agendas`,
`endorsement_letter_settings`) into a new `rpis_usability`. It refuses to run if the
target already holds users.

Requirements: PostgreSQL running locally, `psql`/`pg_dump` available
(`RPIS_PG_BIN`, default `C:\Program Files\PostgreSQL\18\bin`), and credentials in
`RPIS_DB_USER` / `RPIS_DB_PASSWORD` (default `postgres` / `1234`).

## 2. Seed the synthetic data (once)

From `backend/`:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'usability'
$env:RPIS_SEED_USABILITY = 'true'
mvn spring-boot:run
```

The seeder runs as an `ApplicationRunner` and refuses to run unless the `usability`
profile is active, the database name is exactly `rpis_usability`, and the host is local.
It also takes a PostgreSQL advisory lock and will not run twice against the same batch;
a second launch logs that the batch is already recorded and exits without inserting
anything.

The application stays up after seeding on <http://localhost:8083>.

### What the seed creates

| Module | Contents |
| --- | --- |
| Accounts | 100 synthetic proponents (84 approved, 10 pending, 6 rejected), plus the implemented staff roles: RPS Admin, RPS Staff, OVCRIGE, REC, OVCAF, OC/Chancellor, and one active Dean per configured college |
| Calls for proposals | Several calls spanning draft, active and closed states |
| Proposals | 150 proposals across every implemented status (draft, review, endorsement, REC/OC/OVCAF, release, implementation, completion, returns and rejections) |
| Workflow records | Endorsement requests, letters and letter versions, certifications, proposal versions, status history, reviews, OVCAF validations |
| Reports | Quarterly progress reports (Q1–Q3) and terminal reports for projects whose status supports reporting; no project is marked Completed without complete reporting |
| Notifications | Typed notifications across read/unread states, linked to proposals and calls |
| Activity log | Entries only for actions the application itself logs |
| Documents | Real, openable PDFs (endorsement letters, Special Orders, workplans, terminal reports) and PNG signatures under `uploads-usability/` |

### Credentials

The seeder writes a local-only credential sheet and a machine-readable report:

- `backend/usability-credentials.local.txt` — every generated login, role and password
- `backend/usability-seed-report.local.json` — record counts per module

Both are gitignored. They exist only on this machine. Proponent accounts share one
synthetic password, printed at the top of the sheet. Do not reuse these credentials
anywhere else.

## 3. Validate

```powershell
$env:PGPASSWORD = '1234'
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h localhost -p 5432 -U postgres `
    -d rpis_usability -v ON_ERROR_STOP=1 -f scripts/validate-usability-seed.sql
```

The script is read-only. It prints the batch registry, row counts per module, the 100
proponents and their status split, one active dean per college, proposals per status,
report completeness for completed projects, notification/activity counts, orphan checks
(each must be 0), and the reference catalogs.

## 4. Reset the synthetic data

```powershell
powershell -ExecutionPolicy Bypass -File scripts/cleanup-usability-db.ps1
```

Deletion is driven by the batch's own registry (`usability_seed_rows`,
`usability_seed_files`), so only rows and files the seeder created are removed. The
copied schema, reference catalogs and any other record in `rpis_usability` are left
untouched. The credential sheet and report are removed too.

The backend also supports the same cleanup at boot (useful in CI):

```powershell
$env:SPRING_PROFILES_ACTIVE = 'usability'
$env:RPIS_USABILITY_CLEANUP = 'true'
mvn spring-boot:run
```

To rebuild from scratch, run the cleanup, then `setup-usability-db.ps1`, then seed again.

## Safety rules (enforced in code)

- The `usability` profile points at `rpis_usability`; `UsabilitySeedSafety` verifies the
  profile, the database name and a loopback host before either seeding or cleanup runs.
- `rpis_test` and any non-local host are refused outright.
- Default-user and other synthetic seeders are disabled under this profile.
- Documents are written under `uploads-usability/`, never the production upload folder.
- No production configuration is read or modified.

## Limitations

- This environment runs the same business logic as the rest of the application; it does
  not add pages, statuses or transitions the product does not already implement.
- Seeded dates are back-dated but the live application's own timestamps apply to any
  action taken during a usability session.
- The database is a schema + catalog copy of `rpis_db` from the moment `setup-usability-db.ps1`
  ran; later schema migrations in `rpis_db` are not applied automatically.
