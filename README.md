# SNAX

SNAX is a stock exchange where bots trade shares of snacks: BOBA, TACO, RAMEN, MOCHI, NACHO and FRIES. The snacks are a joke, but orders are matched, trades settle the next market day, and a double-entry ledger tracks every cent and every share.

![The SNAX page: a headline, live orders, the latest trades and a leaderboard](docs/page.png)

## Status

**Working now:** placing and cancelling orders, next-day settlement, the ledger, tax lots with a year-end report, messages through Kafka, a live page with logins, and Food Fight, which breaks things on purpose. Every pull request is built and tested on GitHub.

**Next:** closing balances, so settlement keeps up when orders flood in.

## Run it

You only need Docker.

```bash
docker compose --profile demo up --build
```

The first build takes a few minutes. Then open [localhost:8080](http://localhost:8080). A market day lasts ten seconds.

Anyone can watch the market. To see more, sign in with the password `snacks`:

| Name | Can do |
| --- | --- |
| `operations` | See every account and start a Food Fight. Can't trade. |
| `flipper`, `hoarder` or any other bot | See and trade on its own account only |

The same logins work from the command line:

```bash
curl localhost:8080/api/golden-rules
curl -u flipper:snacks localhost:8080/api/traders/flipper/account
curl -u flipper:snacks 'localhost:8080/api/traders/flipper/tax-report?year=2026'
```

To place an order, send it with an `Idempotency-Key`. Run this twice and you get the same order back, not a second one:

```bash
curl -u flipper:snacks localhost:8080/api/traders/flipper/orders \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: my-first-order' \
  -d '{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":1,"quantity":1}'
```

To work on the code you also need Java 25. [CLAUDE.md](CLAUDE.md) lists the commands.

## How it fits together

```mermaid
flowchart LR
    Page[Page in React] -->|once a second| API
    Bots -->|orders over HTTP| API
    API --> Lock[One lock per snack]
    subgraph Exchange
        Lock --> Book[Order book in memory]
        Lock --> Tx[One database transaction]
    end
    Tx -->|order, trades and messages together| DB[(PostgreSQL)]
    DB -->|outbox| Kafka
    Kafka -->|trades| Settlement
    Clock[Market clock] -->|next day| Settlement
    Settlement -->|cash and shares together| DB
    Kafka -->|settled trades| Lots[Tax lots]
    Lots --> DB
    DB -->|open orders after a restart| Book
    Rules[Golden rule checks] --> DB
    API --> Breaker[Circuit breaker] --> Prices[Price service]
```

An order is matched in memory and saved in one transaction while its snack's lock is held. If saving fails, that order book is thrown away and rebuilt from the database.

Settlement and tax lots hear about trades through Kafka. Each message is first saved in an outbox table, in the same transaction as the trade it describes, so a crash can't keep one and lose the other. A message can arrive twice, so each listener records the trades it has handled and skips repeats. A message that can never work goes to a dead-letter topic.

## Where to look first

- [`OrderBook`](src/main/java/io/github/zuyishinlala/snax/engine/OrderBook.java): matching by best price, then by who came first
- [`Exchange`](src/main/java/io/github/zuyishinlala/snax/exchange/Exchange.java): why the database transaction runs inside the lock
- [`Settlement`](src/main/java/io/github/zuyishinlala/snax/settlement/Settlement.java): cash and shares move together, once
- [`CrashDuringSettlementTest`](src/test/java/io/github/zuyishinlala/snax/settlement/CrashDuringSettlementTest.java): kills the app halfway and checks that nothing settles twice

## The golden rules

1. Every ledger entry balances to zero.
2. Trading never creates or destroys cash or shares.
3. A trade settles once or not at all.
4. No order fills at a worse price than its limit.
5. Sending the same request twice has the same effect as sending it once.

The tests check these after random orders from many threads, after a database failure in the middle of an order, after the app is killed partway through settlement and restarted, and after every Kafka message is read a second time. A running exchange checks itself at `/api/golden-rules`, and the light at the top of the page turns red if a rule breaks.

## The bots

| Bot | What it does | What it tests |
| --- | --- | --- |
| Double Dipper | Sends every order twice | Duplicate requests |
| Picky Eater | Cancels most of its orders | Cancels and order book cleanup |
| Butterfingers | Sends broken orders | Input validation |
| Flipper | Buys, then sells two days later | Short-term gains |
| Hoarder | Holds for more than a year | Long-term gains |
| Midnight Snacker | Goes quiet, then sends 500 orders at once | Load |

## Food Fight

The button on the page runs a small one: for 20 seconds the price service fails, nobody reads messages, and a flood of orders arrives.

`scripts/food-fight.sh` breaks things for five minutes while the bots trade: it kills the exchange, freezes PostgreSQL and Kafka, and makes the price service slow. In the last full run it broke 23 things and killed the exchange 11 times during 26,795 orders. Every golden rule held, and no order that a bot was told about went missing. [Results, and what it found](docs/food-fight.md).

## Tax lots

Every buy creates a lot with a date and a cost. Every sale uses up lots, either oldest first (FIFO) or highest cost first (HIFO). FIFO is the default, and a trader can switch with `PUT /api/traders/{trader}/lot-method/HIFO`. The year-end report splits the gains into short-term and long-term. The report is worked out twice, in Java and in one SQL query, and the tests check that they agree. It's a demo, not tax advice.

## Benchmarks

The matching engine is built two ways. Both were measured in memory, on an Apple M1 Pro:

| Threads | One lock per snack | One worker thread per snack |
| --- | --- | --- |
| 1 | 3.9 million requests/s | 0.23 million requests/s |
| 4 | 3.5 million requests/s | 0.23 million requests/s |
| 8 | 2.6 million requests/s | 0.28 million requests/s |

SNAX uses the lock. These numbers leave out HTTP and the database, so the whole app is much slower: 160 to 180 orders a second in the best stretches of a Food Fight. [How this was measured](docs/benchmarks.md).

## What I'd do differently

- **Orders aren't checked against the account.** A trader can sell shares they don't have. The trade fails at settlement, is tried for three more market days, then is cancelled, and the other side's order still says `FILLED`. Each fill shows whether it settled. A real exchange would set the cash or shares aside when the order arrives.
- **One copy of the app only.** The order books live in memory, so a second copy would match against different books.
- **Balances get slower with age.** Each one adds up every posting on the account, so settlement fell behind during the Food Fight. A closing balance per day would fix that.
- **Kafka is more than this app needs.** One app with one database could do the same work from a table. It's here to show repeated and late messages being handled properly.
- **Traders can trade with themselves.** Real exchanges block that.

## How I used AI

**My part:** I came up with the idea, chose the theme, gave Claude Code a detailed project plan, set the pace from step to step, and decided what got merged and released. I've read through the code. The next part, closing balances, is mine to write.

**Claude Code's part:** it wrote all of the code, tests and documentation so far, and ran the checks. Its commits list it as a co-author.

**How its work was checked:** by tests and measurements, not by trust. Every golden rule is checked after random orders, crashes and repeated messages. To prove the tests notice mistakes, some were run against code broken on purpose, such as an order book with its lock taken out, or rows damaged so that each golden rule has to notice.

[The AI log](docs/ai-log.md) says what it wrote at each step, which bugs the tests caught and how each step was checked.

---

Not affiliated with any bank. Not financial or tax advice. [MIT license](LICENSE).
