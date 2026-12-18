# Credentials

The file is not called `secrets.md` on purpose: the owner's AI tools are denied reading any
path containing `secret`, and this file holds only rules and key names, never values.

## Files

| File                        | In git | Purpose                                                    |
|-----------------------------|--------|------------------------------------------------------------|
| `k8s/secret.template.yaml`  | yes    | the schema: every key, a placeholder and the value's origin |
| `k8s/secret.yaml`           | no     | the owner's filled-in copy, ignored by `.gitignore`        |

All values live in one Secret, `sweat-deadline-secrets` in the `krisoo` namespace. The Deployment
reads them key by key through `secretKeyRef`.

## Keys

| Key                 | Environment variable | Origin                                         |
|---------------------|----------------------|------------------------------------------------|
| `database-host`     | `DATABASE_HOST`      | address of the local PostgreSQL server (kept out of the public repository) |
| `database-username` | `DATABASE_USERNAME`  | role on the local PostgreSQL server            |
| `database-password` | `DATABASE_PASSWORD`  | password of that role                          |
| `mail-host`         | `MAIL_HOST`          | SMTP server of the sending mailbox (host name only); the Deployment sets port 587 with required STARTTLS, the only encrypted port the server offers |
| `mail-username`     | `MAIL_USERNAME`      | address of the sending mailbox |
| `mail-password`     | `MAIL_PASSWORD`      | password of that mailbox                       |
| `mail-recipient`    | `MAIL_RECIPIENT`     | address the morning e-mail is sent to |
| `backup-s3-endpoint` | `BACKUP_ENDPOINT`   | R2 S3 endpoint `https://<account-id>.r2.cloudflarestorage.com`, used by the backup CronJob only |
| `backup-s3-bucket`  | `BACKUP_BUCKET`      | name of the R2 bucket for the dumps ([backup.md](backup.md)) |
| `backup-s3-access-key-id` | `AWS_ACCESS_KEY_ID` | access key id of an R2 token limited to that bucket (Object Read & Write) |
| `backup-s3-secret-access-key` | `AWS_SECRET_ACCESS_KEY` | secret of that token |
| `garmin-token-encryption-key` | `GARMIN_TOKEN_ENCRYPTION_KEY` | 32 random bytes, base64; generated once by the owner (command below). Encrypts the Garmin tokens in the database; losing it means logging in to Garmin again |
| `garmin-bootstrap-tokens` | `GARMIN_BOOTSTRAP_TOKENS` | contents of `~/.sweat-deadline/garmin_tokens.json` written by [tools/garmin-login](../../tools/garmin-login/README.md); read only while the database holds no Garmin tokens, stale after the first refresh ([garmin/integration.md](../garmin/integration.md#recommendation-for-the-java-integration)) |

The two Garmin keys and the four `mail-*` keys are `optional` in the Deployment, so the pod starts before they exist. The
database keys are required: a missing one stops the application pod with `CreateContainerConfigError`.
The `backup-s3-*` keys are used only by the backup CronJob: without them its pod fails, the
application is not affected.

Without `GARMIN_TOKEN_ENCRYPTION_KEY` or `GARMIN_BOOTSTRAP_TOKENS` the application still starts and
reports the missing piece at `GET /api/sync`. `GARMIN_BOOTSTRAP_TOKENS` may stay in the Secret after
the hand-over: it is imported only while the database has no tokens, or when the stored chain needs
a new login and the file is a different one (a fresh login).

Values that are not private (ports, database name, `SYNC_MORNING_CRON`, `SYNC_EVENING_CRON`) are
plain `env` entries of the Deployment.
Without one of the `mail-*` keys the application runs and only the e-mail fails
(`GET /api/report`: `NOT_CONFIGURED`).

Generate the token encryption key in PowerShell:

```powershell
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

## Adding a secret

In one change: add the key to `k8s/secret.template.yaml` with a comment naming the environment
variable and the origin of the value, add a row to the table above, and reference it in the
Deployment. Key names are lower-case with hyphens. Then give the owner the new lines to add to
`k8s/secret.yaml` and the command:

```shell
kubectl apply -f k8s/secret.yaml
```

A running pod does not pick up a changed Secret; it needs a restart:

```shell
kubectl -n krisoo rollout restart deployment/sweat-deadline
```

AI tools never read `k8s/secret.yaml` and never ask for its values.
