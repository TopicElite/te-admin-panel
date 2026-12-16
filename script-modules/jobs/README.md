# Script module: jobs

Panel module `jobs` for the game resource `te_jobs` (folder `te_jobs/` of this repository): jobs with grades, type and
locations (`/fivem/jobs`), the faction ban of a character, and the tab "Job" on a faction page. Changes go through the
running server and take effect immediately; while te_jobs does not run, the pages show a notice.

- **Needs:** no other module. Off on a new installation.
- **Rights:** `canViewJobs`, `canManageJobs`.
- **Adds to core pages:** faction ban on the character page, a tab on the faction page; other modules add to the job
  page through its own page slots. Schema profile `te_jobs` (job lists from its tables, also on QBCore/Qbox).
- **User guide:** `docs/handbook/jobs-world.md` (together with the world module); resources: `docs/jobs-world.md`.
