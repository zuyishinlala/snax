# Database notes

The tables are in `src/main/resources/db/migration/`. Flyway applies them when the app starts.

## Rules the database enforces itself

- `unique (trader_id, request_id)` on `orders`: the same request can't create two orders, even if both copies arrive together.
- `remaining between 0 and quantity`: an order can't fill for more than it asked.
- A limit order must have a price, and a market order must not.
- An order is `FILLED` exactly when nothing remains.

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
