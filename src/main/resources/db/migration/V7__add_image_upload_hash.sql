-- A fingerprint of the file as it was uploaded, so the same picture uploaded again (for example
-- when a note is imported again) reuses the stored image instead of storing a copy.
-- Images stored before this column have none.
alter table image add column upload_sha256 text;

create unique index image_upload_sha256_idx on image (upload_sha256) where upload_sha256 is not null;
