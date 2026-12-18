# Database backup

Lost snapshots cannot be read from Garmin again, so the database is dumped every day.

## How it works

- the CronJob in `k8s/sweat-deadline.yaml`: `sweat-deadline-backup`, every day at 03:30 (Europe/Warsaw),
  `concurrencyPolicy: Forbid`.
- Init container `dump` (`postgres:17.12-alpine`) runs `pg_dump --format=custom` with the
  application's own role and writes `sweat-deadline-YYYY-MM-DD.dump` to an `emptyDir`.
- Container `upload` (`amazon/aws-cli`) copies the file to a **Cloudflare R2** bucket over the S3 API.
- Retention: a lifecycle rule on the bucket deletes objects after 14 days. It is set once in the
  Cloudflare dashboard (bucket, Settings, Object lifecycle rules); the CronJob never deletes anything.
- Cost: inside the R2 free tier (10 GB-month storage, 1 million write operations, free egress), see
  the [R2 pricing](https://developers.cloudflare.com/r2/pricing/). A dump is a few hundred
  kilobytes, so 14 of them and ~60 operations a month are far below the limits. Check the pricing
  page before relying on this: Cloudflare changes it.
- Credentials: `backup-s3-*` and `database-*` keys of the Secret, see [credentials.md](credentials.md).
  The R2 token must be limited to this one bucket with "Object Read & Write".
- The dump contains the Garmin tokens, **encrypted** with `GARMIN_TOKEN_ENCRYPTION_KEY`. Keep a copy
  of that key in the owner's password manager. The key is not enough, though: the refresh token is
  rotated on every refresh, so a dump older than the last rotation holds a dead token chain. After
  any restore expect to log in to Garmin again with `tools/garmin-login` (`--force`) and hand over
  fresh tokens ([garmin/integration.md](../garmin/integration.md)).

## One-time setup (owner)

1. Create an R2 bucket (no public access) and an R2 API token with "Object Read & Write" on that bucket.
2. Add a lifecycle rule: delete objects 14 days after upload.
3. Put the endpoint (`https://<account-id>.r2.cloudflarestorage.com`), bucket name and the token's
   access key id and secret into the Secret.

## Check a run

```shell
kubectl --context home -n krisoo create job --from=cronjob/sweat-deadline-backup backup-manual
kubectl --context home -n krisoo logs job/backup-manual -c dump
kubectl --context home -n krisoo logs job/backup-manual -c upload
kubectl --context home -n krisoo delete job backup-manual
```

The `upload` log ends with a listing of the bucket; the newest file must have today's date.

## Restore

Restore into a scratch database first to check the dump, never over the live one by reflex.
With a dump downloaded from R2 (any S3 client; `aws s3 cp s3://<bucket>/<file> . --endpoint-url <endpoint>`):

```shell
createdb --host <server> --username <admin> sweat-deadline-restore
pg_restore --host <server> --username <admin> --dbname sweat-deadline-restore --no-owner --role <application role> <file>.dump
```

Compare row counts of `challenge`, `challenge_snapshot` and `sync_run` with the live database, then
`dropdb sweat-deadline-restore`.

To recover the live database after a disaster: stop the application
(`kubectl -n krisoo scale deployment/sweat-deadline --replicas=0`), drop and recreate the database
(the application role must own it), `pg_restore` as above into it, scale back to 1. Flyway then
finds its history table in the restored data and applies only newer migrations. The restored
Garmin tokens are most likely dead (see above): run the login tool again, put the new
`garmin-bootstrap-tokens` into the Secret and restart the application.

A manual run on 17 December 2026 produced `sweat-deadline-<date>.dump` (about 18 KB) in the bucket. A restore was tried on: _not yet_.
