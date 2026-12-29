import type { CSSProperties } from "react";
import type { Floor, Level } from "./api";
import { count, money } from "./format";

const ROWS = 8;

function Side({ levels, side, most }: { levels: Level[]; side: "sell" | "buy"; most: number }) {
  const rows: (Level | null)[] = [...levels, ...Array<null>(Math.max(0, ROWS - levels.length)).fill(null)];
  if (side === "sell") {
    rows.reverse();
  }
  return (
    <tbody className={`side ${side}`}>
      {rows.map((level, index) => (
        <tr
          key={level ? level.priceInCents : `empty-${index}`}
          style={{ "--depth": level ? level.quantity / most : 0 } as CSSProperties}
        >
          <td>{level ? money(level.priceInCents) : "\u00a0"}</td>
          <td>{level ? count(level.quantity) : ""}</td>
        </tr>
      ))}
    </tbody>
  );
}

export function OrderBook({ book }: { book: Floor["book"] }) {
  const most = Math.max(1, ...book.buyers.concat(book.sellers).map((level) => level.quantity));
  const bestSell = book.sellers[0]?.priceInCents;
  const bestBuy = book.buyers[0]?.priceInCents;
  return (
    <table className="book">
      <thead>
        <tr>
          <th scope="col">Price</th>
          <th scope="col">Shares</th>
        </tr>
      </thead>
      <Side levels={book.sellers} side="sell" most={most} />
      <tbody className="gap">
        <tr>
          <td colSpan={2}>
            {bestSell !== undefined && bestBuy !== undefined
              ? `Sellers above, buyers below, ${money(bestSell - bestBuy)} apart`
              : "Sellers above, buyers below"}
          </td>
        </tr>
      </tbody>
      <Side levels={book.buyers} side="buy" most={most} />
    </table>
  );
}
