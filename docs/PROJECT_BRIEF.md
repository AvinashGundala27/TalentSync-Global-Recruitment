# Project Brief — TalentSync

## Problem

TalentSync Global Recruitment needs one digital workflow for corporate job publishing, candidate applications, and multi-stage hiring. Separate ad-hoc tools make it difficult to keep job information, candidate progress, and recruiter decisions aligned during high-volume hiring drives.

## Users and goals

- **Recruiter:** publish and close job listings; review applicants; move candidates through screening, interviews, offers, rejection, and hire.
- **Candidate:** discover open roles; submit a resume link; see the status of each application.
- **Platform operator:** run independently deployable services, discover service instances, route requests centrally, and protect identity and role-specific operations.

## Functional requirements

1. Register candidates and authenticate candidates and recruiters.
2. Issue expiring signed JWT access tokens with an identity and role claim.
3. Publish, search, view, and close job listings.
4. Submit applications against existing open job records and track personal application statuses.
5. Let recruiters retrieve the applicant pipeline and update application status.
6. Route client calls through a gateway and discover service instances through Eureka.
7. Resolve job-service dynamically from application-service when validating a new application.
8. Create and update the recruitment pipeline through a separately discovered recruitment-service, including a stage-change history.

## Quality requirements

- Keep auth, jobs, applications, routing, and discovery in separately deployable services.
- Require authenticated, role-appropriate access for writes and recruiter pipeline operations.
- Return useful HTTP errors for invalid credentials, missing records, invalid transitions, and unavailable job validation.
- Allow multiple service instances to be addressed by service name for load balancing.
- Keep service secrets configurable through environment variables.

## Architecture

```text
Browser / API client
        |
   API Gateway :8080 ---- JWT validation + lb:// routing
        /       |       |              \
 Auth :8081  Jobs :8082  Applications :8083  Recruitment :8084
       \         ^             |                  ^
        \        | Eureka      | Eureka lookup    |
          Eureka :8761 <--------+------------------+
```

## Main workflow

1. A recruiter signs in and receives a JWT, then publishes a role.
2. A candidate signs in, browses roles, and submits a resume URL for an open job.
3. Application-service resolves job-service through Eureka and confirms the job exists before storing the application.
4. Application-service creates a recruitment pipeline through recruitment-service; the recruiter changes stages and the service records each stage event.
5. The candidate sees the latest stage in their account and can review the pipeline history.

## Prototype boundaries

Accounts, job listings, applications, and recruitment-stage history persist in MySQL. The prototype uses resume URLs rather than file uploads and does not persist interview schedules or offer documents. Production deployment needs managed database storage and migrations, TLS, managed secrets, audit trails, stronger input validation, and operational monitoring.
