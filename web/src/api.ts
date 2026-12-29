export const SNACKS = ["BOBA", "TACO", "RAMEN", "MOCHI", "NACHO", "FRIES"] as const;

export type Snack = (typeof SNACKS)[number];

export interface Level {
  priceInCents: number;
  quantity: number;
}

export interface Trade {
  id: number;
  snack: Snack;
  priceInCents: number;
  quantity: number;
}

export interface Standing {
  trader: string;
  gainInCents: number;
}

export interface Floor {
  today: string;
  prices: {
    pricesInCents: Record<Snack, number>;
    headline: { text: string; snack: Snack; wanted: boolean } | null;
    live: boolean;
  };
  book: { snack: Snack; buyers: Level[]; sellers: Level[] };
  trades: Trade[];
  leaderboard: Standing[];
  rules: { allHold: boolean; violations: Record<string, number>; inTransit: Record<string, number> };
  foodFight: { running: boolean; secondsLeft: number };
}

export interface Me {
  name: string;
  role: "TRADER" | "OPERATIONS";
}

export interface Account {
  cashInCents: number;
  shares: Record<Snack, number>;
}

export interface TaxReport {
  year: number;
  shortTermGainInCents: number;
  longTermGainInCents: number;
}

/** A frozen exchange must not freeze the page. */
const TIMEOUT_MILLIS = 4000;

async function get<T>(path: string): Promise<T> {
  const response = await fetch(path, { signal: AbortSignal.timeout(TIMEOUT_MILLIS) });
  if (!response.ok) {
    throw new Error(`${path} answered ${response.status}`);
  }
  return response.json();
}

function post(path: string, form?: Record<string, string>): Promise<Response> {
  const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? "";
  return fetch(path, {
    method: "POST",
    headers: { "X-XSRF-TOKEN": decodeURIComponent(token) },
    body: form ? new URLSearchParams(form) : undefined,
    signal: AbortSignal.timeout(TIMEOUT_MILLIS),
  });
}

export const getFloor = (snack: Snack) => get<Floor>(`/api/floor?snack=${snack}`);

export const getAccount = (trader: string) => get<Account>(`/api/traders/${encodeURIComponent(trader)}/account`);

export const getTaxReport = (trader: string, year: string) =>
  get<TaxReport>(`/api/traders/${encodeURIComponent(trader)}/tax-report?year=${year}`);

export async function getMe(): Promise<Me | null> {
  const response = await fetch("/api/me", { signal: AbortSignal.timeout(TIMEOUT_MILLIS) });
  return response.status === 200 ? response.json() : null;
}

export async function signIn(username: string, password: string): Promise<boolean> {
  const response = await post("/api/login", { username, password });
  if (response.ok) {
    return true;
  }
  if (response.status === 401) {
    return false;
  }
  throw new Error(`Signing in answered ${response.status}`);
}

export const signOut = () => post("/api/logout");

export const startFoodFight = () => post("/api/operations/food-fight");
