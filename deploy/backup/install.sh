#!/bin/bash
# Sets up the daily database backup on this Mac, and runs a first backup to check it works.
#
#   deploy/backup/install.sh <server> [folder on the server]
#
# <server> is the server as you would give it to ssh, for example "rhizoma" if your
# ~/.ssh/config has a "Host rhizoma" entry. The folder defaults to "rhizoma".
# Run it again to change the settings. To remove the backup, run it with --remove.

set -euo pipefail

label=eu.rhizoma.backup
plist="$HOME/Library/LaunchAgents/$label.plist"
domain="gui/$(id -u)"
script_home="$HOME/Library/Application Support/rhizoma"
backup_dir="$HOME/Backups/rhizoma"

if [ "${1:-}" = "--remove" ]; then
	launchctl bootout "$domain/$label" 2>/dev/null || true
	rm -f "$plist" "$script_home/backup.sh"
	echo "The daily backup is removed. Copies already made stay in $backup_dir."
	exit 0
fi

server="${1:?Usage: deploy/backup/install.sh <server> [folder on the server]}"
remote_dir="${2:-rhizoma}"
here="$(cd "$(dirname "$0")" && pwd)"

# The schedule runs a copy of the script, so it keeps working whatever branch the code is on.
mkdir -p "$script_home" "$backup_dir" "$HOME/Library/LaunchAgents"
install -m 700 "$here/backup.sh" "$script_home/backup.sh"

xml() { printf '%s' "$1" | sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/>/\&gt;/g'; }

# Every day at 13:00. If the Mac is asleep then, it runs when the Mac wakes.
cat >"$plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>Label</key>
	<string>$label</string>
	<key>ProgramArguments</key>
	<array>
		<string>/bin/bash</string>
		<string>$(xml "$script_home/backup.sh")</string>
	</array>
	<key>EnvironmentVariables</key>
	<dict>
		<key>RHIZOMA_SERVER</key>
		<string>$(xml "$server")</string>
		<key>RHIZOMA_REMOTE_DIR</key>
		<string>$(xml "$remote_dir")</string>
		<key>RHIZOMA_BACKUP_DIR</key>
		<string>$(xml "$backup_dir")</string>
	</dict>
	<key>StartCalendarInterval</key>
	<dict>
		<key>Hour</key>
		<integer>13</integer>
		<key>Minute</key>
		<integer>0</integer>
	</dict>
	<key>StandardOutPath</key>
	<string>$(xml "$backup_dir/backup.log")</string>
	<key>StandardErrorPath</key>
	<string>$(xml "$backup_dir/backup.log")</string>
</dict>
</plist>
EOF
plutil -lint -s "$plist"

launchctl bootout "$domain/$label" 2>/dev/null || true
launchctl bootstrap "$domain" "$plist"

echo "The daily backup is set up. Making a first backup now..."
RHIZOMA_SERVER="$server" RHIZOMA_REMOTE_DIR="$remote_dir" RHIZOMA_BACKUP_DIR="$backup_dir" \
	"$script_home/backup.sh"
echo "Done. Copies are in $backup_dir, and backup.log there records each run."
