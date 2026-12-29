# AI log

What Claude Code did on this project, what I decided, and how it was checked. Only things that happened.

## Step 0: Setup (December 28, 2026)

**Written by Claude Code:** the Maven setup, `compose.yaml`, the GitHub Actions build, the health check test, `CLAUDE.md` and this file. There is no exchange code yet.

**My decisions:** keep the snack theme, keep the repo under my own GitHub account, install Java 25.

**Suggested by a tool and rejected:** the Spring starter site generated a `pom.xml` with Spring Boot `4.2.1.RELEASE`. Claude Code checked Maven Central, found that version doesn't exist, and used `4.2.1`.

**How it was checked, by Claude Code:**

- `./mvnw verify` passed against a real PostgreSQL 18 started by Testcontainers.
- `./mvnw spring-boot:run` started the app and its database with one command.
- `/actuator/health` answered `UP`, then `DOWN` after the database was stopped.

## Step 1: The order book

**Written by Claude Code:** all of it, including the tests and the benchmark. The plan was for me to write the order book. I asked Claude Code to write it, first so I could study it, and then to carry on through the later steps.

**Changed along the way:** each price first kept its orders in an `ArrayDeque`. Cancelling from the middle of one means searching the whole line, so it became a `LinkedHashSet`, which keeps the order of arrival and removes any order directly.

**How it was checked, by Claude Code:**

- Six deliberately broken copies of the first version, such as serving the latest order first or trading at the wrong price, each made the tests fail.
- 20,000 random orders gave the same trades as a second, much simpler order book.
- 10,000 random orders from 8 threads kept the golden rules on both engines. With the lock taken out, the same test failed.
- The benchmark numbers are in [benchmarks.md](benchmarks.md).

## Step 2: The API and database

**Written by Claude Code:** the tables, the API, the three bots and the tests.

**A bug the tests found:** Butterfingers sent `"snack": 0` and the app accepted it as BOBA, because the JSON library reads a number as a position in the list. Numbers are now refused there.

**A choice worth knowing:** the database transaction runs inside the order book's lock. The usual `@Transactional` on the outside would release the lock before the commit, and the next order could trade with one the database doesn't have yet.

**How it was checked, by Claude Code:**

- Double Dipper sent 1,000 orders twice each, and exactly 1,000 orders exist.
- 16 copies of one request sent together created one order.
- A database failure in the middle of a two-trade order left nothing behind, and sending it again worked.
- `EXPLAIN` results for the index are in [database.md](database.md).

## Step 3: The ledger and next-day settlement

**Written by Claude Code:** the ledger, settlement, the market clock, the golden-rule checks and the tests.

**A bug the tests found:** four settlement runs at once deadlocked. Each run held a full lock on some accounts, and adding a posting needs a small lock on every account it touches. The fix was a lighter lock (`for no key update`) that doesn't block new postings.

**How it was checked, by Claude Code:**

- A test starts the app as its own process, kills it partway through settling 3,000 trades and starts it again. In the runs so far it was killed after 200 trades. Every trade settled exactly once and the books balanced.
- PostgreSQL refuses a ledger entry that doesn't add up to zero, and refuses to change or delete old ones. Tests cover both.
- A buyer without the cash gets three more market days, then the trade is cancelled and nothing moves.

## Step 4: Tax lots

**Written by Claude Code:** the lots, both lot methods, the two versions of the report, Flipper, Hoarder and the tests.

**A bug the tests found:** one trade that couldn't be settled stopped every trade after it. Settlement now logs that trade, leaves it pending and carries on.

**How it was checked, by Claude Code:**

- The example from the project plan gives the expected gains: $20 long and $5 short with FIFO, $10 and $10 with HIFO.
- On 150 random trades over several years, the Java report and the SQL report agreed for every trader and year.
- Each trader's lots add up to the shares in the ledger. This is now one of the checks at `/api/golden-rules`.
- Over 500 market days, Flipper only had short-term results and Hoarder only long-term ones.

## Step 5: Kafka

**Written by Claude Code:** the outbox, the sender, both listeners, the dead-letter topics and the tests.

**Problems found on the way:**

- After the app was killed, Kafka held on to its messages for 45 seconds before giving them to a running copy. It now waits 10.
- Each message that could never work made the listener fetch the good ones behind it again. It now carries on with the ones it has.
- On a database from before tax lots existed, the golden-rule check reported problems that weren't there. `UpgradeTest` failed because of it, and passes now that the tables record which trades are in the lots.
- With PostgreSQL already running, Spring Boot didn't start Kafka. It now starts whatever is missing.

**A trade-off:** a simulated day now waits for Kafka, so two tax lot tests do less. The random one makes 100 trades instead of 150, and Flipper and Hoarder trade every fifth day instead of every second.

**How it was checked, by Claude Code:**

- About 180 messages were read a second time by each listener. No row changed in the ledger, the settlements or the tax lots.
- A broken message went to the dead-letter topic, and the message after it still worked.
- In a real run with bots, Kafka was paused for 8 seconds. Another 48 trades went through and waited in the outbox. They were sent within about a second of Kafka coming back, and every golden rule held.

## Step 6: Food Fight

**Written by Claude Code:** the circuit breaker, the price service, Midnight Snacker, the bots' resending, the Food Fight script and the tests.

**Problems found on the way:**

- The first version of the script reported a 42-second restart that never happened. Its health check could throw away a good answer. The bots' own log showed orders going through after one second.
- The real five-minute run then showed that the exchange reported itself ready far too late. [Food Fight results](food-fight.md) has the details.

**How it was checked, by Claude Code:**

- The circuit breaker is tested with a fake clock, and with 50 threads arriving at once when only one may pass.
- In the five-minute run, 18 things were broken and the exchange was killed 9 times. Every golden rule held and no confirmed order was lost.
- The test for the late "ready" failed before the fix and passes after it.

## Step 7: The page and logins

**Written by Claude Code:** the page, the logins and access rules, the headlines, the Food Fight button, the Docker setup and the tests.

**A mistake while checking:** the first test of the page's red light faked the wrong request, so the light stayed green and proved nothing. The second one changed a real ledger row in a throwaway database.

**How it was checked, by Claude Code:**

- A trader gets their own account and is refused everyone else's, including through odd spellings of the address. Operations can look at every account but can't trade.
- The one-command setup started from an empty database and was healthy 12 seconds later, with the image already built.
- The page was opened in a browser in light and dark mode and at phone size, with a right and a wrong password.
- During a Food Fight started from the page, the circuit breaker opened, about 600 messages piled up and the light stayed green. The messages were cleared within seconds.
- The five-minute Food Fight ran again with bots that sign in: 23 things broken, 11 kills, every golden rule held and no confirmed order was lost.
- PostgreSQL refused a change to a ledger row. With that protection switched off, a one-cent change turned the light red and broke three of the checks.

## A strict review (December 29, 2026)

**My decision:** go through the whole project again before showing it to anyone.

**Written by Claude Code:** the review, the fixes and their tests. A second Claude agent that hadn't seen the earlier work did most of the review, told to read the code as a skeptical bank engineer would.

**Problems it found, now fixed:**

- A trade made in the last moments of a market day settled a day late, because its message arrived after settlement had started. The earlier tests always waited for messages first, so they hid it.
- The golden rules checked the amounts of a settled trade but not whose accounts they went to. A seller paying the buyer went unnoticed. Now each rule has a test that damages the data and expects that rule to notice.
- A flood of orders could keep the market day from ending. On a small test database with six orders always in progress, it took 1 to 2 seconds instead of about a millisecond.
- Once the checks on the page took longer than two seconds, every open page ran them again.
- Only tests could switch a trader to HIFO.
- With the database frozen, a trader with the right password was told it was wrong. This one turned up while testing the other fixes.

**Found and not fixed:** orders aren't checked against the trader's cash or shares when they're placed. The README says so.

**How it was checked, by Claude Code:**

- The tests for the first four and the last one failed before the fixes and pass after them.
- In a 75-second Food Fight, the exchange was killed 4 times during 9,449 orders. Every golden rule held and no confirmed order was lost.
- In the one-command demo, sending the README's order twice created one order. A request to a frozen database gave up after 30 seconds and worked once the database was back.
