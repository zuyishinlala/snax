const dollars = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" });

export const money = (cents: number) => dollars.format(cents / 100);

export const gain = (cents: number) => (cents > 0 ? "+" : "") + money(cents);

export const count = (number: number) => number.toLocaleString("en-US");

export const day = (date: string) =>
  new Date(`${date}T00:00:00`).toLocaleDateString("en-US", { year: "numeric", month: "long", day: "numeric" });
