# Food Fight results

`scripts/food-fight.sh` starts the exchange, its database, Kafka, the price service and all six bots, each as a separate program or container. While the bots trade, it breaks things in turn, then checks the golden rules. It only touches containers and programs it started itself.

## The five-minute runs

Both on December 28, 2026, on an Apple M1 Pro. The second is after bots had to sign in.

| What | Before logins | With logins |
| --- | --- | --- |
| Things broken | 18 | 23 |
| Times the exchange was killed | 9 | 11 |
| Orders | 50,911 | 26,795 |
| Trades | 38,566 | 16,861 |
| Trades settled | 33,067 | 14,910 |
| Trades waiting for the next market day | 5,499 | 1,951 |
| Trades cancelled because someone couldn't pay | 0 | 0 |
| Requests the bots had to send again | 843 | 1,300 |
| Times the circuit breaker opened | 5 | 7 |
| **Golden rules broken** | **0** | **0** |
| **Confirmed orders that went missing** | **0** | **0** |

These runs test correctness, not speed. The second had about half the orders, and I don't know why. Other programs were keeping the computer busy, but signing in was new too. In its best stretches it took 160 to 180 orders a second, close to the first run.

The last row compares every order number a bot was given with the database, so it would catch an order that the exchange confirmed and then lost.

## What it breaks

1. Kills the exchange, the way a power cut would (`kill -9`), and starts it again
2. Freezes PostgreSQL for 8 seconds
3. Freezes Kafka for 8 seconds
4. Makes the price service slow for 8 seconds, then makes half its answers errors
5. Freezes PostgreSQL and kills the exchange while it's stuck
6. Freezes Kafka and kills the exchange

## What keeps it standing

| Problem | What handles it |
| --- | --- |
| The exchange dies in the middle of an order | The order, its trades and its messages are one transaction, so all of it is saved or none of it |
| A bot gets no answer | It sends the same request again with the same ID, waiting longer each time. The exchange never creates a second order for it. |
| The exchange dies after sending a message but before noting that | The message goes out twice, and the listeners skip the second one |
| Kafka is down | Trading carries on and messages wait in the outbox |
| The price service is slow | Half a second is the limit. After five failures in a row the circuit breaker stops calling for ten seconds, and the last known prices are used. |

## What it found

**The exchange said "not ready" while it was working.** After a restart, orders were flowing within a second or two, but the health check stayed red for up to 30 seconds more. On startup the exchange settled leftover trades before reporting itself ready, and the pile grew during the fight. A load balancer would have kept customers away from a working exchange. Settlement now catches up after the exchange is ready, and a test checks it. In a 75-second run after the fix, all three restarts took 4 to 7 seconds. In the second five-minute run, ten of the eleven took 7 seconds or less and the last took 13.

**Settlement can't keep up with a flood.** A market day was meant to last 5 seconds, but only 19 days passed in the first run and 14 in the second, because settling each day's trades took longer than that. Nothing was lost, only late. Each trade checks two balances, and a balance adds up every entry the account has ever had. A closing balance per day would fix that.

## Noticing trouble at 3 a.m.

- `/actuator/health` turns red when the database can't be reached
- `/api/golden-rules` lists any broken rule, and counts messages still on their way. A count that keeps growing means something has stopped reading them.
- The log has a line each time the circuit breaker opens or closes
