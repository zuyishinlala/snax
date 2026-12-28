# AI log

What Claude Code did on this project, what I changed or rejected, and how it was checked. Only things that happened.

## Step 0: Setup (December 28, 2026)

**Written by Claude Code:** the Maven setup, `compose.yaml`, the GitHub Actions build, the health check test, `CLAUDE.md` and this file. There is no exchange code yet.

**My decisions:** keep the snack theme, keep the repo under my own GitHub account, install Java 25.

**Suggested by a tool and rejected:** the Spring starter site generated a `pom.xml` with Spring Boot `4.2.1.RELEASE`. Claude Code checked Maven Central, found that version doesn't exist, and used `4.2.1`.

**How it was checked, by Claude Code:**

- `./mvnw verify` passed against a real PostgreSQL 18 started by Testcontainers.
- `./mvnw spring-boot:run` started the app and its database with one command.
- `/actuator/health` answered `UP`, then `DOWN` after the database was stopped.
