# Benchmarks

## Matching engine: a lock or a worker thread?

Both versions keep one order book per snack and let one thread at a time use a book.

- **Lock** (`LockMatchingEngine`): the calling thread takes that snack's lock and does the matching itself.
- **Worker** (`WorkerMatchingEngine`): each snack has one thread with a queue. The caller hands over the order and waits for the answer.

| Threads | Engine | Median requests/s | Slowest round | Fastest round |
| --- | --- | --- | --- | --- |
| 1 | Lock | 3,871,308 | 3,353,152 | 4,011,743 |
| 1 | Worker | 228,373 | 224,736 | 236,454 |
| 4 | Lock | 3,493,831 | 3,333,589 | 3,530,624 |
| 4 | Worker | 225,165 | 217,805 | 231,598 |
| 8 | Lock | 2,618,307 | 2,439,703 | 2,669,925 |
| 8 | Worker | 276,342 | 267,740 | 284,727 |

### Decision: the lock

Callers need the trades back straight away, so with a worker every request pays for two thread switches: one to wake the worker and one to wake the caller. The matching itself takes well under a microsecond, so the switching costs far more than the work. The lock version is also easier to follow in a debugger.

The lock gets slower as threads are added because they compete for six books. A worker would make more sense if callers didn't wait for a result, or if orders arrived in batches.

### How this was measured

- Apple M1 Pro, 10 processors, 16 GB, macOS 27.2.1, on battery, OpenJDK 25.0.5.1, December 28, 2026
- 400,000 requests a round over six snacks: about 90% limit orders at prices from $1.95 to $2.05, and 10% cancels
- Median of 7 rounds after 3 warm-up rounds, with a new engine each round and the same random orders every time (seed 42)
- Matching in memory only. There is no HTTP and no database, so the full app is much slower than this.
- A simple timing loop, not JMH, so treat small differences as noise. The gap here is about tenfold or more.

```bash
./mvnw -q test-compile && java -cp target/classes:target/test-classes io.github.zuyishinlala.snax.engine.EngineBenchmark
```
