# SNAX

A stock exchange where bots trade shares of snacks. One Spring Boot app, Java 25, PostgreSQL.

## Commands

Docker must be running for all of these.

| Task | Command |
| --- | --- |
| Start everything with only Docker | `docker compose --profile demo up --build` |
| Start the app, its database and Kafka | `./mvnw spring-boot:run` |
| Start it with the bots trading | `./mvnw spring-boot:run -Dspring-boot.run.arguments=--snax.bots.enabled=true` |
| Check that it is up | `curl localhost:8080/actuator/health` |
| Build and run every test | `./mvnw verify` |
| The same, faster, in two processes | `./mvnw verify -DforkCount=2` |
| Work on the page, with the app running | `cd web && npm install && npm run dev` (needs Node 24) |
| Run one test class | `./mvnw test -Dtest=HealthCheckTest` |
| Open a database shell | `docker compose exec postgres psql -U snax` |
| Five minutes of breaking things, then check every rule | `scripts/food-fight.sh` |
| Stop the database and Kafka, keep their data | `docker compose stop` |

`spring-boot:run` starts PostgreSQL and Kafka from `compose.yaml` by itself. Tests ignore those and start throwaway ones with Testcontainers.

## Layout

| Path | What it holds |
| --- | --- |
| `src/main/java/io/github/zuyishinlala/snax/` | Application code |
| `src/main/java/io/github/zuyishinlala/snax/engine/` | Order books and matching. Plain Java, no Spring. |
| `src/main/java/io/github/zuyishinlala/snax/exchange/` | Orders: API, service and SQL |
| `src/main/java/io/github/zuyishinlala/snax/messages/` | The outbox, Kafka topics and dead letters |
| `src/main/java/io/github/zuyishinlala/snax/ledger/` | Accounts and double-entry bookkeeping |
| `src/main/java/io/github/zuyishinlala/snax/settlement/` | Next-day settlement and the market day schedule |
| `src/main/java/io/github/zuyishinlala/snax/tax/` | Tax lots and the year-end report |
| `src/main/java/io/github/zuyishinlala/snax/market/` | The market clock |
| `src/main/java/io/github/zuyishinlala/snax/rules/` | SQL checks for the golden rules, also at `/api/golden-rules` |
| `src/main/java/io/github/zuyishinlala/snax/prices/` | The outside price service and the circuit breaker around it |
| `src/main/java/io/github/zuyishinlala/snax/logins/` | Sign-in and who may see what |
| `src/main/java/io/github/zuyishinlala/snax/floor/` | Everything the page shows, in one call |
| `src/main/java/io/github/zuyishinlala/snax/foodfight/` | The Food Fight button |
| `src/main/java/io/github/zuyishinlala/snax/bots/` | The bots. They only use the public API. |
| `src/main/resources/db/migration/` | Database tables. Never edit a migration that is already on `main`; add a new one. |
| `src/main/resources/application.properties` | Configuration |
| `src/test/java/io/github/zuyishinlala/snax/` | Tests |
| `web/` | The page: React, TypeScript and Salt |
| `compose.yaml` | Local PostgreSQL and Kafka, and the whole demo |
| `.github/workflows/build.yml` | Build and tests on GitHub |
| `scripts/food-fight.sh` | Breaks things on purpose, using its own containers |
| `docs/` | AI log, benchmarks, database notes and Food Fight results |

## Code style

- Money is a whole number of cents in a `long`, never a `double` or `float`.
- Prefer immutable types. Use records for plain data.
- Inject dependencies through the constructor.
- Trading dates come from `MarketClock`, never from the computer's clock. Other code that depends on time takes a `Clock`.
- Test names say what should happen. Random tests print their seed. Replay one with `-Dsnax.seed=<seed>`.
- Tests that need a database use real PostgreSQL, not an in-memory substitute.
- A new address in the API is refused until `AccessRules` lists it.
- Comment only where the code would surprise a reader.
- Kafka can deliver a message twice. Every listener must give the same result when it does.
- Keep the PostgreSQL and Kafka versions the same in `compose.yaml` and `TestcontainersConfiguration`.

## Git

- One branch and one pull request per step. Small commits, short literal messages.
- Never commit secrets or `.env` files.
