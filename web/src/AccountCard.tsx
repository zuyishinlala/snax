import { H2, Text } from "@salt-ds/core";
import { getAccount, getTaxReport, type Snack, SNACKS } from "./api";
import { count, gain, money } from "./format";
import { usePolling } from "./usePolling";

export function AccountCard({ trader, year, mine }: { trader: string; year: string; mine: boolean }) {
  const key = `${trader} ${year}`;
  const { data, isFor, failing } = usePolling(
    () => Promise.all([getAccount(trader), getTaxReport(trader, year)]),
    3000,
    key,
  );
  const [account, tax] = isFor === key && data && !failing ? data : [];
  return (
    <section className="card account">
      <H2 styleAs="h3">{mine ? "Your account" : `Account of ${trader}`}</H2>
      <dl>
        <div>
          <dt>Cash</dt>
          <dd>{account ? money(account.cashInCents) : "…"}</dd>
        </div>
        {SNACKS.map((snack: Snack) => (
          <div key={snack}>
            <dt>{snack}</dt>
            <dd>{account ? count(account.shares[snack] ?? 0) : "…"}</dd>
          </div>
        ))}
        <div>
          <dt>Short-term gains, {year}</dt>
          <dd>{tax ? gain(tax.shortTermGainInCents) : "…"}</dd>
        </div>
        <div>
          <dt>Long-term gains, {year}</dt>
          <dd>{tax ? gain(tax.longTermGainInCents) : "…"}</dd>
        </div>
      </dl>
      <Text styleAs="label" color="secondary">
        {failing ? "Can't load this account. You may need to sign in again." : "Demo only. Not tax advice."}
      </Text>
    </section>
  );
}
