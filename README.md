# TalentSync — Enterprise Talent Acquisition & Candidate Pipeline

TalentSync is a runnable reference platform for publishing corporate roles, accepting candidate applications, and coordinating a multi-stage recruitment pipeline. It uses independently deployable Spring Boot services behind a Spring Cloud API gateway, with Eureka discovery and load-balanced service-to-service calls.

## Run it

Prerequisites: Docker Desktop with Compose. Copy `.env.example` to `.env` and change the demo passwords and `JWT_SECRET` before deployment. From this directory:

```sh
docker compose up --build
```

Open **http://localhost:8080** for the TalentSync hiring workspace and **http://localhost:8761** for Eureka. Compose starts MySQL and creates the `talentsync` database and application user. Stop with `Ctrl+C`; `docker compose down` keeps database data in its named volume, while `docker compose down -v` deletes it.

For local development, install Java 17, Maven, and MySQL Server. Open `mysql/setup-local.sql` in MySQL Workbench and run it once as a MySQL administrator; it creates the database and least-privilege application user used by the service defaults. Change the sample password in that SQL file and set the same `DB_PASSWORD` in each STS launch configuration if you choose a different password.

The local Spring configuration connects to `localhost:3306` as `talentsync`. You can override `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` in each STS launch configuration. Keep the same `JWT_SECRET` value in Auth, Gateway, Job, Application, and Recruitment launch configurations. Set `RECRUITER_SIGNUP_CODE` in the Auth Service launch configuration before creating new recruiter accounts. Demo users are disabled by default; set `DEMO_ACCOUNTS_ENABLED=true` only for a local demonstration. Build from this directory with `mvn package`, then start MySQL, Eureka, Auth, Job, Recruitment, Application, and Gateway in that order. Each service can also be started with `mvn -pl <module> -am spring-boot:run`.

When `DEMO_ACCOUNTS_ENABLED=true`, the demo accounts are `recruiter@talentsync.demo` / `Recruiter123!` and `candidate@talentsync.demo` / `Candidate123!`. Otherwise, candidates can register directly and recruiters must supply the invite code configured in `RECRUITER_SIGNUP_CODE`. Set a unique `JWT_SECRET` of at least 32 characters before deployment; `.env.example` shows the variables. The sample secret and credentials are for local demonstration only.

## Services

| Service | Port | Responsibility |
| --- | ---: | --- |
| API Gateway | 8080 | Request routing, bearer-token validation, role checks, service load balancing |
| Eureka Server | 8761 | Service registration and discovery |
| Auth Service | 8081 | Candidate/recruiter registration and sign-in, signed JWT issuance |
| Job Service | 8082 | MySQL-backed job search and full recruiter CRUD; multiple instances can be load-balanced |
| Recruitment Service | 8084 | Candidate pipeline stages, recruiter decisions, and stage history |
| Application Service | 8083 | Candidate applications and recruiter pipeline view; resolves jobs and coordinates stages via Eureka |

The browser interface is served by the gateway. Jobs can be browsed without signing in. Candidate accounts can apply and track their own applications; recruiter accounts can publish roles and update candidate stages. Application Service validates a job with Job Service and creates or updates the candidate pipeline in Recruitment Service.

Authorization is role-based: candidates can register directly and read only their own applications; recruiter registration requires a private invite code; recruiters can publish and manage roles, review all applications, and set pipeline stages. The API Gateway enforces endpoint roles and each service repeats the relevant token and role checks. Tokens use HS256 signatures, an issuer, unique token IDs, and expiration. Passwords are stored as BCrypt hashes.

Candidate and recruiter accounts, job listings, submitted applications, and recruitment stage history are stored in MySQL tables. The services share the `talentsync` schema for this coursework deployment; each service owns its own tables. Sample job listings are seeded only when the jobs table is empty. Demo accounts are seeded only when `DEMO_ACCOUNTS_ENABLED=true` and the account table has no matching demo user.

## API quick reference

All calls go through `http://localhost:8080`. Protected routes take `Authorization: Bearer <accessToken>`.

For a ready-to-import Postman collection and instructor demonstration steps for JWT roles, job CRUD, and two-instance load balancing, see [the Postman rubric guide](docs/POSTMAN_JWT_CRUD_LOAD_BALANCING.md).

| Method | Route | Access | Purpose |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | Public | Candidate registration; recruiter registration also requires the configured `recruiterCode` |
| POST | `/api/auth/login` | Public | Sign in: `{ "email", "password" }` |
| GET | `/api/jobs?q=java` | Public | Search open roles |
| GET | `/api/jobs/{id}` | Public | Read a role |
| GET | `/api/jobs/manage` | Recruiter | List open, closed, and removed roles |
| GET | `/api/jobs/instance` | Recruiter | Show which Job Service instance handled the request |
| POST | `/api/jobs` | Recruiter | Create `{ "title", "department", "location", "description", "skills" }` |
| PUT | `/api/jobs/{id}` | Recruiter | Replace editable fields on a role |
| DELETE | `/api/jobs/{id}` | Recruiter | Remove a role from public listings while retaining its applications |
| PATCH | `/api/jobs/{id}/close` | Recruiter | Close a role |
| POST | `/api/applications` | Candidate | Apply `{ "jobId":1, "resumeUrl":"https://…" }` |
| GET | `/api/applications/mine` | Candidate | See own applications and latest stages |
| GET | `/api/applications` | Recruiter | Review the candidate pipeline |
| PATCH | `/api/applications/{id}/status` | Recruiter | Set `SCREENING`, `INTERVIEW`, `OFFER`, `REJECTED`, or `HIRED` |
| GET | `/api/recruitment/pipelines` | Recruiter | Review all recruitment pipelines |
| GET | `/api/recruitment/pipelines/mine` | Candidate | Review own recruitment pipeline |
| GET | `/api/recruitment/pipelines/{applicationId}/history` | Candidate or recruiter | View stage history |

Example login (works when demo seeding is enabled or those users already exist in MySQL):

```sh
curl -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"email":"candidate@talentsync.demo","password":"Candidate123!"}'
```

### Demonstrate Job Service load balancing

The Gateway routes through `lb://job-service`, and Application Service uses a load-balanced `RestClient` when it checks a role. In STS, start one Job Service at its default port `8082`, then duplicate its Spring Boot launch configuration and set `SERVER_PORT=8085` in the duplicate's **Environment** tab. Both instances must use the same database, Eureka URL, and JWT secret. The Eureka page at `http://localhost:8761` should list two `JOB-SERVICE` instances. In Postman, call `GET http://localhost:8080/api/jobs/instance` repeatedly with a recruiter bearer token; the response includes an `instanceId` and port so you can see requests reach separate instances. The [Postman rubric guide](docs/POSTMAN_JWT_CRUD_LOAD_BALANCING.md) also documents running two Job Service replicas with Docker Compose.

### Recruiter registration in STS

Set `RECRUITER_SIGNUP_CODE` in the Auth Service launch configuration's **Environment** tab. Use that same code in the recruiter sign-up form. Existing accounts, including the demo recruiter, are unaffected. Do not use the sample placeholder as a real deployment secret.

## Project rubric map

1. **Microservice implementation:** Auth, Job, Application, Recruitment, API Gateway, and Eureka run as separate Spring Boot services. Eureka registers the services and the Application Service coordinates Job and Recruitment calls.
2. **JWT authentication:** HS256 tokens carry the TalentSync issuer, role, unique token ID, and expiration. Passwords use BCrypt; recruiter sign-up requires an invite code; the gateway and protected services enforce roles.
3. **CRUD and load balancing:** recruiters can create, read, update, and remove jobs. The Gateway uses `lb://job-service`, and Application Service calls Job Service through Spring Cloud LoadBalancer. Follow the load-balancing steps above to register two Job Service instances.
4. **MOOC completion:** complete two instructor-approved courses and submit their provider-issued certificates or verification links separately; the application cannot create course certificates.
5. **Previous LinkedIn deliverable:** see [article draft and feedback survey](docs/ARTICLE_AND_SURVEY.md) if your instructor still requires it.

## Important scope notes

This is a coursework-ready prototype. Accounts, jobs, applications, and pipeline stages persist in MySQL. Uploaded CV files are represented by resume URLs; the sample does not store the files themselves. A production system should use managed database services and migrations, add audit logging, configure TLS/secret management, and strengthen validation and rate limiting. Monitoring exposes Spring Actuator health and info endpoints per service.

## MOOC rubric evidence

MOOC certificates are individual course-completion evidence, not a feature the project can generate. Complete two instructor-approved MOOCs and submit both provider-issued certificates or verification links with the project. Do not mark a certificate complete before the course provider issues it.
