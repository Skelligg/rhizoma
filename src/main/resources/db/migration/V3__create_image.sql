-- Images the owner uploaded for posts. The file itself lives in the images directory.
create table image (
	id            bigint generated always as identity primary key,
	file_name     text        not null unique,
	original_name text        not null,
	width         int         not null,
	height        int         not null,
	created_at    timestamptz not null default now()
);
