create table logins (
    name          text primary key,
    password_hash text not null,
    role          text not null check (role in ('TRADER', 'OPERATIONS')),
    trader_id     bigint unique references traders,
    check ((role = 'TRADER') = (trader_id is not null))
);
