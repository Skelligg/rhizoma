-- Anonymous commenters. The browser keeps a random token in a cookie; only its SHA-256 hash is
-- stored here, with the name the site gave that browser.
create table commenter (
	id         bigint generated always as identity primary key,
	token_hash text        not null unique,
	name       text        not null unique,
	created_at timestamptz not null default now()
);

-- A comment is by a commenter, or by the owner when commenter_id is empty.
-- A held comment waits for the owner's approval and is shown to no one else.
create table comment (
	id           bigint generated always as identity primary key,
	post_id      bigint      not null references post (id) on delete cascade,
	commenter_id bigint      references commenter (id),
	body         text        not null,
	held         boolean     not null default false,
	created_at   timestamptz not null default now()
);

create index comment_post_idx on comment (post_id, created_at);
create index comment_held_idx on comment (held) where held;
