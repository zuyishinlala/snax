# Database notes

The tables are in `src/main/resources/db/migration/`. Flyway applies them when the app starts.

## Rules the database enforces itself

- `unique (trader_id, request_id)` on `orders`: the same request can't create two orders, even if both copies arrive together.
- `remaining between 0 and quantity`: an order can't fill for more than it asked.
- A limit order must have a price, and a market order must not.
- An order is `FILLED` exactly when nothing remains.
- A ledger entry must add up to zero for each asset when its transaction commits.
- Ledger entries and postings can't be updated or deleted. Emptying the whole table with `truncate` still works, which the tests rely on.
- `unique (trade_id)` on `ledger_entries`: a trade can't settle twice.
- A trader login must belong to a trader, and an operations login must not.

## The index on open orders

```sql
create index orders_open on orders (snack, id) where status = 'OPEN';
```

After a restart, the app rebuilds each snack's order book from the orders that are still open. Most orders are finished, so the index only covers the open ones.

`EXPLAIN ANALYZE` for BOBA's open orders, with 500,000 orders of which 5,000 are open:

| | Plan | Rows read and thrown away | Time |
| --- | --- | --- | --- |
| Without the index | Parallel scan of the whole table, 3 processes | about 498,000 | 15.5 ms |
| With the index | Index scan, then only the matching rows | 0 | 1.2 ms |

The index takes 248 kB and the table 52 MB. Each time is the second of two runs, on PostgreSQL 18.7 in Docker on an Apple M1 Pro, December 28, 2026.

## One trade in the ledger

Ben buys 5 BOBA from Ana at $2.05. One entry, four postings, zero for each asset:

| Account | Cash (cents) | BOBA |
| --- | --- | --- |
| Ben | -1,025 | +5 |
| Ana | +1,025 | -5 |
| **Total** | **0** | **0** |

There is no balance column. A balance is the sum of an account's postings, so it can always be traced back to the entries that made it, and there is no second copy to fall out of step.

## The outbox

A trade has to be saved in PostgreSQL and sent to Kafka, and a crash can land between the two. So the message is saved first, in the `outbox` table, in the same transaction as the trade. A separate job sends waiting messages in order and marks them as sent.

If the app dies after sending and before marking, the message goes out again. Two primary keys make that harmless:

| Table | One row for | What a repeated message does |
| --- | --- | --- |
| `settlements` | Each trade settlement has heard about | Nothing, the trade is already there |
| `trades_in_lots` | Each trade that is already in the tax lots | Nothing, the trade is already there |

`outbox_unsent` is an index on unsent messages only, so finding them stays quick as the sent ones pile up.
