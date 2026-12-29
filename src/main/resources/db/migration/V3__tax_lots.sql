alter table traders
    add column lot_method text not null default 'FIFO';

create table tax_lots (
    id            bigint generated always as identity primary key,
    trader_id     bigint not null references traders,
    snack         text   not null,
    acquired_on   date   not null,
    cost_in_cents bigint not null check (cost_in_cents >= 0),
    quantity      bigint not null check (quantity > 0),
    remaining     bigint not null check (remaining between 0 and quantity),
    trade_id      bigint unique references trades
);

comment on column tax_lots.cost_in_cents is 'For one share';
comment on column tax_lots.trade_id is 'Null for the shares a trader started with';

create index tax_lots_open on tax_lots (trader_id, snack) where remaining > 0;

create table lot_sales (
    id             bigint generated always as identity primary key,
    lot_id         bigint not null references tax_lots,
    trade_id       bigint not null references trades,
    sold_on        date   not null,
    price_in_cents bigint not null check (price_in_cents > 0),
    quantity       bigint not null check (quantity > 0),
    unique (trade_id, lot_id)
);

create index lot_sales_by_lot on lot_sales (lot_id);

-- Shares that were already owned before lots existed become one lot each, bought today at the usual price.
insert into tax_lots (trader_id, snack, acquired_on, cost_in_cents, quantity, remaining)
select a.trader_id, a.asset, (select today from market_day), 200, sum(p.amount), sum(p.amount)
from accounts a
join postings p on p.account_id = a.id
where a.trader_id is not null and a.asset <> 'CASH'
group by a.trader_id, a.asset
having sum(p.amount) > 0;
