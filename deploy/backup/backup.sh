#!/bin/bash
# Copies the rhizoma database from the server to this Mac.
#
# It asks PostgreSQL on the server for a copy of the database (pg_dump), saves it in
# ~/Backups/rhizoma, and deletes copies older than 30 days. The database password never
# leaves the server. Uploaded images are not copied: see docs/backups.md.
#
# install.sh sets this up to run once a day. To run it by hand:
#   RHIZOMA_SERVER=rhizoma deploy/backup/backup.sh
#
# Settings, from the environment:
#   RHIZOMA_SERVER       the server, as you would give it to ssh (required)
#   RHIZOMA_REMOTE_DIR   the folder of the rhizoma code on the server, from your home folder
#                        there (default: rhizoma)
#   RHIZOMA_BACKUP_DIR   where the copies go on this Mac (default: ~/Backups/rhizoma)
#   RHIZOMA_BACKUP_DAYS  how many days copies are kept (default: 30)

set -euo pipefail
umask 077 # copies hold personal data: only you can read them

server="${RHIZOMA_SERVER:?Set RHIZOMA_SERVER to the server, as you would give it to ssh}"
remote_dir="${RHIZOMA_REMOTE_DIR:-rhizoma}"
backup_dir="${RHIZOMA_BACKUP_DIR:-$HOME/Backups/rhizoma}"
keep_days="${RHIZOMA_BACKUP_DAYS:-30}"

target="$backup_dir/rhizoma-$(date +%Y-%m-%d-%H%M).dump"
partial="$target.partial"

log() { printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"; }

# A backup that fails at night would otherwise fail without anyone noticing.
finish() {
	local status=$?
	rm -f "$partial"
	if [ "$status" -ne 0 ]; then
		log "Backup failed."
		osascript -e 'display notification "The daily backup failed. See ~/Backups/rhizoma/backup.log." with title "rhizoma"' 2>/dev/null || true
	fi
}
trap finish EXIT

mkdir -p "$backup_dir"

# BatchMode: fail at once if ssh would need to ask for a password, instead of waiting forever.
ssh -o BatchMode=yes -o ConnectTimeout=30 "$server" \
	"cd $(printf '%q' "$remote_dir") && docker compose -f deploy/compose.yaml --env-file deploy/.env exec -T postgres pg_dump --username=rhizoma --dbname=rhizoma --format=custom" \
	>"$partial"

# A real copy starts with PostgreSQL's mark. Anything else is an error message or nothing.
if [ "$(head -c 5 "$partial")" != "PGDMP" ]; then
	log "The server did not send a database copy."
	exit 1
fi

mv "$partial" "$target"
log "Saved $(basename "$target") ($(du -h "$target" | cut -f1 | tr -d ' '))."

# Old copies go only after a new one has been saved, so the newest copies always remain.
find "$backup_dir" -name 'rhizoma-*.dump' -type f -mtime +"$keep_days" -print -delete |
	while read -r old; do log "Deleted $(basename "$old"), older than $keep_days days."; done
