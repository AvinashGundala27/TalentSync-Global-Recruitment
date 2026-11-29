# LinkedIn article draft and survey

## Article draft

### A clearer journey from job post to offer

Hiring is a series of important conversations, but the systems behind it often scatter job details, applications, and decisions across separate tools. Candidates are left wondering what happens after they apply. Recruiters spend time reconciling records instead of focusing on people.

TalentSync is a small demonstration of a more connected approach. It brings job discovery, candidate applications, and recruiter pipeline updates into one flow. A candidate can browse a role, submit a resume link, and check progress. A recruiter can publish openings and move an application through screening, interview, offer, and final decision.

The project is built as cooperating services: identity, jobs, applications, recruitment coordination, service discovery, and an API gateway. The application service validates job listings and hands application stages to the recruitment service, which keeps a history of decisions. This separation makes each part easier to evolve and lets services find each other by name. Signed, expiring tokens and role-based checks protect the actions that belong to candidates and recruiters.

The prototype also makes its limits visible. Accounts, jobs, applications, and stage history persist in MySQL. It is intended for learning and demonstration rather than real hiring. A production system would need managed storage, careful privacy controls for candidate records, and stronger operational safeguards.

The design question I want to explore is simple: which parts of the hiring journey most need clarity for candidates and recruiters? A short feedback survey can help prioritize the next iteration around real user needs rather than assumptions.

## Feedback survey

Use these questions with classmates or intended users; report the number of respondents and avoid collecting sensitive personal information.

1. Which role best describes you? Candidate / Recruiter / Hiring manager / Other.
2. How clear is the current application status flow? 1 (not clear) to 5 (very clear).
3. Which feature would save you the most time? Role search / Resume submission / Status updates / Interview scheduling / Recruiter pipeline.
4. What information do you expect to see after submitting an application? (Short answer.)
5. Which concerns would prevent you from using a hiring platform? Privacy / Unclear status / Accessibility / Missing roles / Other.
6. What is one improvement you would make first? (Short answer.)

## Publication and results checklist

- Edit the draft into your own voice, publish it from your LinkedIn account, then replace this note with the post URL and date.
- Share the survey, summarize respondent count and aggregate findings, and record one design change those findings motivated.
- Do not claim publication or survey results until those actions have actually happened.
