# Postman guide: JWT, job CRUD, and load balancing

TalentSync already implements the requested rubric features in its Auth Service, API Gateway, Job Service, and Eureka setup. This guide demonstrates them using the ready-to-import collection at `postman/TalentSync-Rubric-1-2.postman_collection.json`.

## Import the collection

1. Open Postman and select **Import**.
2. Choose the JSON file `postman/TalentSync-Rubric-1-2.postman_collection.json` from the project folder.
3. Open the collection’s **Variables** tab and set `candidateEmail`, `candidatePassword`, `recruiterEmail`, and `recruiterPassword` to accounts already registered in TalentSync.
4. Keep `baseUrl` as `http://localhost:8080` when using the local STS services.

The collection does not include passwords or tokens. Its login requests capture each successful `accessToken` into `candidateToken` or `recruiterToken` automatically.

## Show JWT authentication and role authorization

1. Start MySQL, Eureka, Auth Service, Job Service, Recruitment Service, Application Service, and API Gateway.
2. Send **Candidate sign in - capture JWT**. A successful response is HTTP 200 and includes `accessToken`, `tokenType`, `role`, and `expiresIn`. Show the response body to your instructor; do not share the token outside the demonstration.
3. Send **Recruiter sign in - capture JWT**. The response should contain role `RECRUITER` and its token is saved for the protected job requests.
4. Send **Candidate cannot manage recruiter jobs (expect 403)**. It should return HTTP 403 because the token identifies a candidate.
5. Send **Missing token cannot manage jobs (expect 401)**. It should return HTTP 401 because no bearer token was sent.

The Gateway validates tokens and role access before routing, and the protected services verify the same bearer token and role themselves.

## Demonstrate job CRUD

Run the requests in the **Recruiter job CRUD and load balancing** folder in this order:

1. **Create job** sends `POST /api/jobs`, returns HTTP 201, and saves the new id in `createdJobId`.
2. **Read created job** sends `GET /api/jobs/{id}` and returns HTTP 200.
3. **List recruiter-managed jobs** sends `GET /api/jobs/manage` with the recruiter token.
4. **Update created job** sends `PUT /api/jobs/{id}`.
5. Optionally send **Close created job**, then send **Delete created job**. Delete returns HTTP 204 and soft-deletes the role so the existing application references remain intact.

Each protected request uses the recruiter bearer token captured during login. Public job search does not require a token.

## Demonstrate load balancing

In STS, keep the normal Job Service running on port `8082`, then duplicate its Spring Boot run configuration and set `SERVER_PORT=8085` in the duplicate’s **Environment** tab. Both instances must use the same MySQL database, Eureka URL, and `JWT_SECRET`. Wait until Eureka at `http://localhost:8761` shows two `JOB-SERVICE` instances.

Docker Compose can also start two Job Service replicas because the service has no fixed host port mapping or fixed container name:

```sh
docker compose up --build --scale job-service=2
```

In Postman, send **Read Job Service instance - run repeatedly for load balancing** several times or run that request repeatedly in the Collection Runner. The response returns the Eureka `instanceId` and port that served the call. `jobServiceInstancesSeen` records distinct instances. In the STS setup, `jobServicePortsSeen` should include `8082` and `8085`; with Compose replicas, both may report port `8082`, while their instance IDs differ.

This demonstrates the Gateway route `lb://job-service` selecting registered Job Service instances. Application Service also uses Spring Cloud’s load-balanced `RestClient` when it looks up a job before accepting an application.
