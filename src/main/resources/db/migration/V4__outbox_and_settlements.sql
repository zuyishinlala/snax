create table outbox (
    id          bigint generated always as identity primary key,
    topic       text        not null,
    message_key text        not null,
    payload     text        not null,
    created_at  timestamptz not null default now(),
    sent_at     timestamptz
);

create index outbox_unsent on outbox (id) where sent_at is null;

-- Settlement keeps its own record of each trade it hears about. The primary key is what makes a repeated message harmless.
create table settlements (
    trade_id       bigint primary key references trades,
    snack          text   not null,
    buyer_id       bigint not null references traders,
    seller_id      bigint not null references traders,
    price_in_cents bigint not null check (price_in_cents > 0),
    quantity       bigint not null check (quantity > 0),
    trade_day      date   not null,
    settles_on     date   not null,
    status         text   not null default 'PENDING' check (status in ('PENDING', 'SETTLED', 'CANCELLED')),
    failures       int    not null default 0
);

insert into settlements (trade_id, snack, buyer_id, seller_id, price_in_cents, quantity, trade_day, settles_on, status,
                         failures)
select t.id, t.snack, buy.trader_id, sell.trader_id, t.price_in_cents, t.quantity, t.trade_day, t.settles_on,
       t.settlement, t.settlement_failures
from trades t
join orders buy on buy.id = t.buy_order_id
join orders sell on sell.id = t.sell_order_id;

-- The trades that are already in tax lots, which includes every trade settled so far. The primary key makes a repeated
-- message harmless here too.
create table trades_in_lots (
    trade_id bigint primary key references trades
);

insert into trades_in_lots (trade_id)
select trade_id from settlements where status = 'SETTLED';

create index settlements_due on settlements (settles_on, trade_id) where status = 'PENDING';

alter table trades
    drop column settles_on,
    drop column settlement,
    drop column settlement_failures;
