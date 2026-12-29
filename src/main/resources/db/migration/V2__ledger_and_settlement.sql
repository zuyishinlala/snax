create table market_day (
    only_row boolean primary key default true check (only_row),
    today    date not null
);

insert into market_day (today) values (date '2026-01-01');

-- An account holds one asset. The accounts without a trader belong to the exchange, which hands out the opening balances.
create table accounts (
    id        bigint generated always as identity primary key,
    trader_id bigint references traders,
    asset     text not null check (asset in ('CASH', 'BOBA', 'TACO', 'RAMEN', 'MOCHI', 'NACHO', 'FRIES')),
    unique nulls not distinct (trader_id, asset)
);

insert into accounts (asset)
values ('CASH'), ('BOBA'), ('TACO'), ('RAMEN'), ('MOCHI'), ('NACHO'), ('FRIES');

create table ledger_entries (
    id          bigint generated always as identity primary key,
    market_day  date        not null,
    description text        not null,
    trade_id    bigint unique references trades,
    created_at  timestamptz not null default now()
);

create table postings (
    id         bigint generated always as identity primary key,
    entry_id   bigint not null references ledger_entries,
    account_id bigint not null references accounts,
    amount     bigint not null check (amount <> 0)
);

create index postings_by_entry on postings (entry_id);
create index postings_by_account on postings (account_id) include (amount);

create function check_entry_balances() returns trigger
    language plpgsql as
$$
begin
    if exists (select 1
               from postings p join accounts a on a.id = p.account_id
               where p.entry_id = new.entry_id
               group by a.asset
               having sum(p.amount) <> 0) then
        raise exception 'Ledger entry % does not balance', new.entry_id using errcode = 'check_violation';
    end if;
    return null;
end;
$$;

-- Deferred, so it looks at the whole entry when the transaction commits rather than after each posting.
create constraint trigger entry_balances
    after insert on postings
    deferrable initially deferred
    for each row
execute function check_entry_balances();

create function refuse_ledger_change() returns trigger
    language plpgsql as
$$
begin
    raise exception 'Ledger rows are never changed or deleted. Add a new entry instead.';
end;
$$;

create trigger entries_are_permanent
    before update or delete on ledger_entries
    for each statement
execute function refuse_ledger_change();

create trigger postings_are_permanent
    before update or delete on postings
    for each statement
execute function refuse_ledger_change();

alter table trades
    add column trade_day           date not null default date '2026-01-01',
    add column settles_on          date not null default date '2026-01-02',
    add column settlement          text not null default 'PENDING'
        check (settlement in ('PENDING', 'SETTLED', 'CANCELLED')),
    add column settlement_failures int  not null default 0;

alter table trades
    alter column trade_day drop default,
    alter column settles_on drop default;

create index trades_to_settle on trades (settles_on, id) where settlement = 'PENDING';
