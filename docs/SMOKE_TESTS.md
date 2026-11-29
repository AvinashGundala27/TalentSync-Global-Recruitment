# Local end-to-end smoke check

After `docker compose up --build` reports all services running, use this checklist in the browser at `http://localhost:8080`:

1. Confirm the home page shows two open sample roles; search for `Java` and confirm the Java role remains.
2. Sign in as `candidate@talentsync.demo` / `Candidate123!`, apply with an HTTPS resume URL, and confirm the new application appears under **My applications**.
3. Sign out and sign in as `recruiter@talentsync.demo` / `Recruiter123!`; publish a test job and confirm it appears in the public role list.
4. Open **Recruiter desk**, change the candidate's status to `INTERVIEW`, then sign in as the candidate and confirm the status is visible.
5. Open `http://localhost:8761` and confirm `API-GATEWAY`, `AUTH-SERVICE`, `JOB-SERVICE`, and `APPLICATION-SERVICE` register.
6. Confirm a candidate token cannot publish a job, and a request without a token cannot change application status.

Remove test records by restarting the services; this prototype uses in-memory data. Automated JWT unit tests are included under `common/src/test`. Run the Maven reactor with `mvn test` in an environment with Java 17 and Maven installed.
