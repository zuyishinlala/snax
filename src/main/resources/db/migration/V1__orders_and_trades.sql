create table traders (
    id         bigint generated always as identity primary key,
    name       text        not null unique,
    created_at timestamptz not null default now()
);

create table orders (
    id                   bigint generated always as identity primary key,
    trader_id            bigint      not null references traders,
    request_id           text        not null,
    snack                text        not null check (snack in ('BOBA', 'TACO', 'RAMEN', 'MOCHI', 'NACHO', 'FRIES')),
    side                 text        not null check (side in ('BUY', 'SELL')),
    type                 text        not null check (type in ('LIMIT', 'MARKET')),
    limit_price_in_cents bigint      check (limit_price_in_cents > 0),
    quantity             bigint      not null check (quantity > 0),
    remaining            bigint      not null check (remaining between 0 and quantity),
    status               text        not null check (status in ('OPEN', 'FILLED', 'CANCELLED')),
    created_at           timestamptz not null default now(),
    unique (trader_id, request_id),
    check ((type = 'LIMIT') = (limit_price_in_cents is not null)),
    check ((status = 'FILLED') = (remaining = 0))
);

create index orders_open on orders (snack, id) where status = 'OPEN';

create table trades (
    id             bigint generated always as identity primary key,
    snack          text        not null,
    buy_order_id   bigint      not null references orders,
    sell_order_id  bigint      not null references orders,
    price_in_cents bigint      not null check (price_in_cents > 0),
    quantity       bigint      not null check (quantity > 0),
    created_at     timestamptz not null default now()
);

create index trades_by_buy_order on trades (buy_order_id);
create index trades_by_sell_order on trades (sell_order_id);

insert into traders (name)
values ('double-dipper'), ('picky-eater'), ('butterfingers'), ('midnight-snacker'), ('flipper'), ('hoarder');
