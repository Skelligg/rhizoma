-- Readers who asked for an email when a new post is published. A subscriber gets emails only
-- once confirmed_at is set. The token is in every link sent to them; unsubscribing deletes the row.
create table subscriber (
	id                   bigint generated always as identity primary key,
	email                text        not null unique,
	token                text        not null unique,
	confirmed_at         timestamptz,
	confirmation_sent_at timestamptz,
	created_at           timestamptz not null default now()
);

-- Posts whose emails have been sent, so taking a post off the site and back on sends nothing new.
create table announced_post (
	post_id      bigint      primary key references post (id) on delete cascade,
	announced_at timestamptz not null default now()
);

-- Emails waiting to be sent. A job sends them and records the outcome; failures are tried again later.
create table outbox (
	id              bigint generated always as identity primary key,
	recipient       text        not null,
	subject         text        not null,
	body            text        not null,
	unsubscribe_url text,
	created_at      timestamptz not null default now(),
	next_attempt_at timestamptz not null default now(),
	attempts        int         not null default 0,
	last_error      text,
	sent_at         timestamptz
);

create index outbox_waiting_idx on outbox (next_attempt_at) where sent_at is null;
