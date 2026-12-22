-- How often each post was opened on each day. No post means the front page. Nothing about the
-- reader is kept: a visit only raises a number.
create table page_view (
	day     date   not null,
	post_id bigint references post (id) on delete cascade,
	views   bigint not null,
	unique nulls not distinct (day, post_id)
);

create index page_view_post_idx on page_view (post_id);
