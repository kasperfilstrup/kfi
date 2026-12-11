# Backup file format

The app keeps a plain JSON copy of the user's data in a folder they choose (Settings → Backup), as
`shufflefit-backup.json`. The app has no Internet permission; if the folder is a Google Drive folder, the Drive app syncs it.

## Top level

| Key | Meaning |
|---|---|
| `format` | Always `"shufflefit-backup"` |
| `schema` | Integer, starts at 1. Bumped whenever the layout changes in a way old code could not read |
| `appVersion` | App version that wrote the file (informational) |
| `exportedAt` | Epoch milliseconds |
| `settings` | Same fields as `Config` (durations, equipment, `blocked`, sound options…) |
| `history` | One object per session: `ts`, `sec`, `n`, `kind`, `early`, `ids`, `ph` (phase per id), `felt`, `back`, `skip` |
| `favourites` | `id`, `name`, `items: [{id, p}]` (exercise id and phase) |
| `lastPlan`, `dismissedFlags` | Last started plan and "keep" answers for the hide suggestions |

## Rules that keep old backups restorable

1. **Never rename or reuse an exercise id** in `tools/exercises.mjs`. Backups refer to exercises by id. Ids that no longer exist are silently dropped on restore.
2. **Adding an optional field** needs no schema bump: the reader gives missing fields a default (see `historyFromJson` and `Config.fromJson`).
3. **Anything else** (renaming, changing meaning, moving a field): bump `Backup.SCHEMA` and append one function to `Backup.migrations` that upgrades a parsed file from the previous schema in place.
4. A file with a higher `schema` than the app knows is refused with a message, never partly read.
5. Restore validates everything (value ranges, string lengths, array sizes, a 16 MB cap) and ignores unknown content.

## Fixtures

`docs/fixtures/backup-v1.json` is a real file written by version 0.1.4 (synthetic data). When a new schema is introduced, add its fixture next to it and
check that every fixture still restores on a test device.
