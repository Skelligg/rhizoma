-- Which post an email announces, so that taking the post off the site stops the emails that have
-- not gone out, and deleting the post deletes them. Empty for confirmation emails.
alter table outbox add column post_id bigint references post (id) on delete cascade;

create index outbox_post_idx on outbox (post_id);

-- When the first email about the post went out. Empty while nobody has been told of it: the post
-- can then be announced afresh if it is taken off the site and published again.
alter table announced_post add column first_sent_at timestamptz;

-- Earlier announcements do not say whether they were sent, so they count as sent.
update announced_post set first_sent_at = announced_at;
