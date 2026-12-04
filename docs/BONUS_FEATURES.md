# Qaryati bonus features

These two features extend the original Qaryati project as bonus work. The English Java Swing desktop interface makes them available alongside the village directory and its existing records.

## Bonus 1 — Corrections with evidence and review

Signed-in contributors can suggest a change to a historical event year or a recorded population count. Each submission includes a proposed value and an HTTP or HTTPS source URL. Qaryati saves the original value and shows the submission under **Corrections → My submissions**.

An administrator opens **Corrections → Review queue** to compare the values and inspect the source. Approving a correction updates the published value and its source in one transaction. Rejecting it requires a reason. The review record keeps the contributor, source, reviewer, decision, and timestamps. If the underlying record changes or is removed, an attempted approval returns a conflict and the reviewer can reject the outdated submission.

To demonstrate the flow, open a village with a historical event or population record, select **Suggest a correction**, and submit a new value with an evidence URL. Verify that the public record still shows the original value. Approve the submission from the review queue and reopen the record to see its updated value and source. Direct editing of existing historical events and population records requires an administrator.

| API operation | Access |
| --- | --- |
| `POST /api/v1/corrections` | Signed-in contributor |
| `GET /api/v1/corrections/mine` | Signed-in contributor, own submissions |
| `GET /api/v1/corrections/review` | Administrator, optional `status` filter |
| `PUT /api/v1/corrections/{id}/decision` | Administrator |

## Bonus 2 — Historical population comparison

Open **Population comparison**, choose two villages, and select **Compare villages**. The chart and source table show each recorded count by year. A missing count is marked **No record**. A recorded zero is displayed as zero.

The growth summary uses the earliest and latest years for which both villages have records. It shows each village’s absolute and percentage change over the same interval. The summary requires at least two shared years. When the starting count is zero, the absolute change is shown and the percentage is unavailable.

For a demonstration, enter a record for both villages in two common years and add a third year for just one village. The chart and table show all three years, and the growth calculation uses the two shared endpoints.

The public operation is `GET /api/v1/villages/population-comparison?firstVillageId=1&secondVillageId=2`. Use the IDs of two different villages in your database.

## Open the Java desktop interface

1. Start MySQL with `docker compose up -d qaryati-db`.
2. Run `QaryatiApplication.main()` in IntelliJ using the default development profile. Flyway applies the correction workflow migration on startup.
3. The **Qaryati — Palestinian Village Archive** window opens when the application is ready. Anyone can browse village profiles, statistics, nearby villages, and population comparisons. Sign in with an existing Qaryati account to manage records within its permissions.

The Swing code is in `src/main/java/com/qaryati/desktop`. It replaces the terminal menu and uses the Spring Boot API in the same process. Production and test profiles run without a desktop window. The header image is a generated illustration of Palestinian highland architecture and olive terraces.
