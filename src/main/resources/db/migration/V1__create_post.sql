-- A post is a draft while published_at is empty, and public from published_at onwards.
create table post (
	id            bigint generated always as identity primary key,
	slug          text        not null unique,
	title         text        not null,
	body_markdown text        not null,
	published_at  timestamptz,
	created_at    timestamptz not null default now()
);

create index post_published_at_idx on post (published_at desc);
