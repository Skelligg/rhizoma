# Backups

Once a day, the owner's Mac copies the site's database from the server. The database holds everything people send to the site: posts, comments, email addresses. Uploaded images are not copied: posts written in Obsidian keep their images in the Obsidian vault, and importing the notes again brings them back.

This is the stage 0 backup. It does not meet the stage 1 gate in `DECISIONS.md`: it runs only when the Mac is on, it is kept at the owner's home and not at a second provider, and it leaves out the images. A backup that meets the gate must run before accounts open.

## What it does

- `deploy/backup/backup.sh` connects to the server over ssh and asks PostgreSQL there for a copy of the database (`pg_dump`). The database password never leaves the server.
- The copy is saved in `~/Backups/rhizoma` as `rhizoma-<date>-<time>.dump`. Only your user can read it. Copies older than 30 days are deleted, but only after a new copy has been saved.
- Each run writes one line to `~/Backups/rhizoma/backup.log`. A failed run also shows a notification.
- It runs every day at 13:00. If the Mac is asleep then, it runs when the Mac wakes. If the Mac is switched off, that day is skipped.

The copies hold personal data. Keep FileVault switched on, so the Mac's disk is encrypted.

## Setting it up

You need to be able to log in to the server with an ssh key, without typing a password. Add the server to `~/.ssh/config`, so it has a short name and the key's passphrase comes from the macOS keychain:

```
Host rhizoma
    HostName <the server's IP address>
    User <your user on the server>
    IdentityFile ~/.ssh/id_ed25519
    UseKeychain yes
    AddKeysToAgent yes
```

Check that `ssh rhizoma docker ps` works without asking for anything. Your user on the server must be allowed to run `docker` (it is in the `docker` group). Then run, from the repository:

```
deploy/backup/install.sh rhizoma
```

It sets up the daily run and makes a first backup straight away, so you see at once whether it works. If the rhizoma code on the server is not in a folder called `rhizoma` in your home folder there, give its folder as a second argument.

To make a backup by hand at any time:

```
launchctl kickstart gui/$(id -u)/eu.rhizoma.backup
```

To remove the daily run: `deploy/backup/install.sh --remove`. Copies already made stay.

## Restoring

Restoring replaces everything in the database with the copy. Anything sent to the site after the copy was made is lost.

1. Copy the backup to the server:
   `scp ~/Backups/rhizoma/rhizoma-<date>-<time>.dump rhizoma:`
2. On the server, in the rhizoma folder, stop the application, so nobody writes to the database during the restore:
   `docker compose -f deploy/compose.yaml --env-file deploy/.env stop app`
3. Load the copy:
   `docker compose -f deploy/compose.yaml --env-file deploy/.env exec -T postgres pg_restore --username=rhizoma --dbname=rhizoma --clean --if-exists --no-owner < ~/rhizoma-<date>-<time>.dump`
4. Start the application again:
   `docker compose -f deploy/compose.yaml --env-file deploy/.env up -d app`
5. If the images were lost too (a new server), import the Obsidian notes again on `/write/import`. Each note finds its post by title and brings its images back. Images uploaded on the write page, and not through an import, have to be uploaded again.

On a new server, set it up first as in the deploy instructions, with the same `deploy/.env`, and start it once, so the database exists. Then follow the steps above.

Delete the copy from the server once the restore is done: `rm ~/rhizoma-<date>-<time>.dump`.
