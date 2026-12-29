import {
  Banner,
  BannerContent,
  Button,
  H1,
  H2,
  StatusIndicator,
  Table,
  TBody,
  TD,
  Text,
  TH,
  THead,
  ToggleButton,
  ToggleButtonGroup,
  TR,
} from "@salt-ds/core";
import { useEffect, useState } from "react";
import { AccountCard } from "./AccountCard";
import { type Floor, getFloor, getMe, type Me, type Snack, SNACKS, signOut, startFoodFight } from "./api";
import { count, day, gain, money } from "./format";
import { OrderBook } from "./OrderBook";
import { SignIn } from "./SignIn";
import { usePolling } from "./usePolling";

function BooksLight({ floor, failing }: { floor: Floor; failing: boolean }) {
  if (failing) {
    return (
      <span className="light">
        <StatusIndicator status="warning" /> Can't check the books right now
      </span>
    );
  }
  const problems = Object.keys(floor.rules.violations);
  return (
    <span className="light">
      <StatusIndicator status={floor.rules.allHold ? "success" : "error"} />
      {floor.rules.allHold ? "The books balance" : `The books don't balance: ${problems.join(", ")}`}
    </span>
  );
}

function FoodFightCard({ floor, onStart, problem }: { floor: Floor; onStart: () => void; problem: string }) {
  const { running, secondsLeft } = floor.foodFight;
  const waiting = Object.values(floor.rules.inTransit).reduce((sum, rows) => sum + rows, 0);
  return (
    <section className="card fight">
      <div>
        <H2 styleAs="h3">{running ? `Food Fight! ${secondsLeft} seconds left` : "Food Fight"}</H2>
        <Text>
          {running
            ? `The price service is failing, so orders use the ${floor.prices.live ? "newest" : "last known"} prices. Nobody is reading messages, and ${count(waiting)} are piling up. The light should stay green.`
            : "Break the price service, stop the messages and flood the exchange with orders for 20 seconds. Then watch the light: it should stay green."}
        </Text>
        {problem && <Text color="error">{problem}</Text>}
      </div>
      <Button appearance="solid" sentiment="negative" disabled={running} onClick={onStart}>
        Start a Food Fight
      </Button>
    </section>
  );
}

export function App() {
  const [snack, setSnack] = useState<Snack>("BOBA");
  const [me, setMe] = useState<Me | null>(null);
  const [lookingAt, setLookingAt] = useState<string>();
  const [signInReason, setSignInReason] = useState<{ text: string; name: string }>();
  const [fightProblem, setFightProblem] = useState("");
  const { data: floor, failing } = usePolling(() => getFloor(snack), 1000, snack);

  const refreshMe = () => getMe().then(setMe, () => setMe(null));
  useEffect(() => {
    refreshMe();
  }, []);

  if (!floor) {
    return (
      <main className="page">
        <H1>SNAX</H1>
        <Text>{failing ? "The exchange isn't answering. Trying again every second." : "Opening the exchange…"}</Text>
      </main>
    );
  }

  async function fight() {
    if (me?.role !== "OPERATIONS") {
      setSignInReason({ text: "Only operations can start a Food Fight.", name: "operations" });
      return;
    }
    const response = await startFoodFight().catch(() => undefined);
    setFightProblem(response?.ok ? "" : "The Food Fight didn't start. Try again in a moment.");
  }

  const { headline, pricesInCents } = floor.prices;
  const account = me?.role === "TRADER" ? me.name : me ? lookingAt : undefined;

  return (
    <main className="page">
      <header>
        <H1 className="name">SNAX</H1>
        <Text color="secondary">{day(floor.today)}</Text>
        <BooksLight floor={floor} failing={failing} />
        {me ? (
          <span className="me">
            <Text>{me.name}</Text>
            <Button
              appearance="bordered"
              onClick={async () => {
                await signOut().catch(() => undefined);
                setLookingAt(undefined);
                refreshMe();
              }}
            >
              Sign out
            </Button>
          </span>
        ) : (
          <Button
            className="me"
            appearance="bordered"
            onClick={() => setSignInReason({ text: "See your own account, or run a Food Fight.", name: "" })}
          >
            Sign in
          </Button>
        )}
      </header>

      {failing && (
        <Banner status="warning">
          <BannerContent>The exchange isn't answering. Trying again every second.</BannerContent>
        </Banner>
      )}

      <section className="news" aria-label="Snack news">
        <Text styleAs="display3" as="p">
          {headline ? `${headline.text}.` : "No snack news yet."}
        </Text>
        <Text color="secondary">
          Bots trade shares of six snacks here and follow the news. Every trade moves cash and shares the next market day,
          and the light at the top is green while everything adds up.
        </Text>
      </section>

      <ToggleButtonGroup
        className="snacks"
        aria-label="Snack"
        value={snack}
        onChange={(event) => setSnack(event.currentTarget.value as Snack)}
      >
        {SNACKS.map((name) => (
          <ToggleButton key={name} value={name}>
            {name} <span className="price">{money(pricesInCents[name])}</span>
          </ToggleButton>
        ))}
      </ToggleButtonGroup>

      <div className="floor">
        <section className="card">
          <H2 styleAs="h3">Open orders for {floor.book.snack}</H2>
          <OrderBook book={floor.book} />
        </section>

        <section className="card">
          <H2 styleAs="h3">Latest trades</H2>
          <Table divider="tertiary">
            <THead>
              <TR>
                <TH>Snack</TH>
                <TH className="number">Price</TH>
                <TH className="number">Shares</TH>
              </TR>
            </THead>
            <TBody>
              {floor.trades.map((trade) => (
                <TR key={trade.id}>
                  <TD>{trade.snack}</TD>
                  <TD className="number">{money(trade.priceInCents)}</TD>
                  <TD className="number">{count(trade.quantity)}</TD>
                </TR>
              ))}
            </TBody>
          </Table>
          {floor.trades.length === 0 && <Text color="secondary">No trades yet.</Text>}
        </section>

        <section className="card">
          <H2 styleAs="h3">Who's winning</H2>
          <Table divider="tertiary">
            <THead>
              <TR>
                <TH>Trader</TH>
                <TH className="number">Gain from trading</TH>
              </TR>
            </THead>
            <TBody>
              {floor.leaderboard.map((standing) => (
                <TR key={standing.trader}>
                  <TD>
                    {me?.role === "OPERATIONS" ? (
                      <button type="button" className="trader" onClick={() => setLookingAt(standing.trader)}>
                        {standing.trader}
                      </button>
                    ) : (
                      standing.trader
                    )}
                  </TD>
                  <TD className={`number ${standing.gainInCents < 0 ? "loss" : "win"}`}>{gain(standing.gainInCents)}</TD>
                </TR>
              ))}
            </TBody>
          </Table>
          <Text styleAs="label" color="secondary">
            {me?.role === "OPERATIONS"
              ? "Pick a trader to see their account."
              : "One trader's gain is another's loss, so these add up to zero."}
          </Text>
        </section>
      </div>

      {account && <AccountCard trader={account} year={floor.today.slice(0, 4)} mine={me?.role === "TRADER"} />}

      <FoodFightCard floor={floor} onStart={fight} problem={fightProblem} />

      <footer>
        <Text styleAs="label" color="secondary">
          Not affiliated with any bank. Not financial or tax advice.
        </Text>
      </footer>

      {signInReason && (
        <SignIn
          reason={signInReason.text}
          suggestedName={signInReason.name}
          onClose={() => setSignInReason(undefined)}
          onSignedIn={() => {
            setSignInReason(undefined);
            refreshMe();
          }}
        />
      )}
    </main>
  );
}
