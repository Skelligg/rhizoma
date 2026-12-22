-- The colour a commenter's name is shown in, as #rrggbb. Grown from the same seed as the name.
-- Commenters from before this column have none and are shown in the text colour.
alter table commenter add column colour text;
