#!/bin/bash
# Runs the exchange with its bots, breaks things while they trade, then checks every golden rule.
# Usage: scripts/food-fight.sh [seconds]    (300 if you leave it out)
#
# Everything it breaks is its own: the containers and data of the "snax-food-fight" Compose project, and the programs
# started below.
set -euo pipefail
cd "$(dirname "$0")/.."

FIGHT_SECONDS=${1:-300}
OUT=target/food-fight
APP=http://localhost:8180
PRICES=http://localhost:8181
export SNAX_KAFKA_PORT=9192
APP_PID="" BOTS_PID="" PRICES_PID=""

compose() { docker compose -p snax-food-fight "$@" < /dev/null 2>> "$OUT/compose.log"; }
sql() { docker compose -p snax-food-fight exec -T postgres psql -U snax -qAt; }
log() { printf '%4d s  %s\n' $((SECONDS - START)) "$1" | tee -a "$OUT/timeline.txt"; }

stop_everything() {
	for pid in $BOTS_PID $APP_PID $PRICES_PID; do kill "$pid" 2> /dev/null || true; done
	compose unpause > /dev/null || true
	compose stop > /dev/null || true
}

start_app() {
	java -jar "$OUT/snax.jar" --server.port=8180 \
		--spring.datasource.url="jdbc:postgresql://$DATABASE/snax" --spring.datasource.username=snax \
		--spring.datasource.password=local-dev-only --spring.kafka.bootstrap-servers=localhost:$SNAX_KAFKA_PORT \
		--snax.prices.built-in=false --snax.prices.url=$PRICES --snax.market.day-length=5s >> "$OUT/app.log" 2>&1 &
	APP_PID=$!
}

wait_for_app() {
	for _ in $(seq 1 240); do
		[[ $(curl -s -m 2 "$APP/actuator/health") == *'"status":"UP"'* ]] && return
		sleep 0.5
	done
	echo "The exchange didn't come back. See $OUT/app.log" && exit 1
}

kill_app() { kill -9 "$APP_PID"; wait "$APP_PID" 2> /dev/null || true; }

restart_app() {
	local from=$SECONDS
	start_app
	wait_for_app
	log "The exchange is back after $((SECONDS - from)) s"
}

trouble() { curl -s -o /dev/null -X POST "$PRICES/trouble?delayMillis=$1&failPercent=$2"; }

rm -rf "$OUT" && mkdir -p "$OUT"
START=$SECONDS
./mvnw -B -ntp -q -DskipTests package
cp target/snax-*.jar "$OUT/snax.jar"
trap stop_everything EXIT
compose down -v > /dev/null
compose up -d --wait > /dev/null
DATABASE=$(compose port postgres 5432)
until docker compose -p snax-food-fight exec -T postgres pg_isready -q -h localhost -U snax < /dev/null; do sleep 0.5; done

java -cp "$OUT/snax.jar" -Dloader.main=io.github.zuyishinlala.snax.prices.SnackPriceServer \
	org.springframework.boot.loader.launch.PropertiesLauncher 8181 > "$OUT/prices.log" 2>&1 &
PRICES_PID=$!
start_app
wait_for_app
java -cp "$OUT/snax.jar" -Dloader.main=io.github.zuyishinlala.snax.bots.BotApplication \
	org.springframework.boot.loader.launch.PropertiesLauncher --snax.bots.url=$APP --snax.bots.pause=50ms \
	--logging.level.io.github.zuyishinlala.snax.bots=debug > "$OUT/bots.log" 2>&1 &
BOTS_PID=$!

START=$SECONDS
log "The bots are trading"
round=0
while [ $((SECONDS - START)) -lt "$FIGHT_SECONDS" ]; do
	sleep 5
	case $((round % 6)) in
		0) log "Killed the exchange"; kill_app; restart_app ;;
		1) log "Froze PostgreSQL for 8 s"; compose pause postgres; sleep 8; compose unpause postgres ;;
		2) log "Froze Kafka for 8 s"; compose pause kafka; sleep 8; compose unpause kafka ;;
		3) log "Made the price service slow for 8 s, then unreliable for 4 s"; trouble 3000 0; sleep 8; trouble 0 50; sleep 4; trouble 0 0 ;;
		4) log "Froze PostgreSQL and killed the exchange"; compose pause postgres; sleep 2; kill_app; compose unpause postgres; restart_app ;;
		5) log "Froze Kafka and killed the exchange"; compose pause kafka; sleep 3; kill_app; compose unpause kafka; restart_app ;;
	esac
	round=$((round + 1))
done

sleep 5
kill "$BOTS_PID" && wait "$BOTS_PID" 2> /dev/null || true
BOTS_PID=""
log "The bots went home"
# The exchange reuses its last golden-rules answer for two seconds, so wait for one from after the bots stopped.
sleep 3
for _ in $(seq 1 120); do
	RULES=$(curl -s -m 20 "$APP/api/golden-rules" || true)
	[[ $RULES == *'"inTransit":{}'* ]] && break
	sleep 0.5
done
log "Golden rules: $RULES"

LOST=$({
	echo "create temp table confirmed (id bigint); copy confirmed from stdin;"
	grep -o 'Confirmed order [0-9]*' "$OUT/bots.log" | awk '{print $3}' | sort -un
	echo '\.'
	echo "select count(*) from confirmed c where not exists (select 1 from orders o where o.id = c.id);"
} | sql)

{
	echo "| What | How many |"
	echo "| --- | --- |"
	echo "| Things broken | $round |"
	echo "| Times the exchange was killed | $(grep -c 'illed the exchange' "$OUT/timeline.txt") |"
	echo "select '| Orders | ' || count(*) || ' |' from orders;
		select '| Trades | ' || count(*) || ' |' from trades;
		select '| Trades settled | ' || count(*) || ' |' from settlements where status = 'SETTLED';
		select '| Trades waiting for the next market day | ' || count(*) || ' |' from settlements where status = 'PENDING';
		select '| Trades cancelled because someone couldn''t pay | ' || count(*) || ' |' from settlements where status = 'CANCELLED';
		select '| Market days | ' || today - date '2026-01-01' || ' |' from market_day;" | sql
	echo "| Requests the bots had to send again | $(grep -c 'Resending' "$OUT/bots.log" || true) |"
	echo "| Times the circuit breaker opened | $(grep -c -- '-> OPEN' "$OUT/app.log" || true) |"
	echo "| Confirmed orders that went missing | $LOST |"
} | tee "$OUT/results.md"

if [[ $RULES == *'"allHold":true'* && $RULES == *'"inTransit":{}'* && $LOST == 0 ]]; then
	echo "Every golden rule holds."
	kill "$APP_PID" && wait "$APP_PID" 2> /dev/null || true
	APP_PID=""
	compose down -v > /dev/null
else
	echo "Something broke. The database is still in the snax-food-fight containers, and the logs are in $OUT."
	exit 1
fi
