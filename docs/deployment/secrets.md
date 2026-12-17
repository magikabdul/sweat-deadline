# Secrets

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
| `database-username` | `DATABASE_USERNAME`  | role on the local PostgreSQL server            |
| `database-password` | `DATABASE_PASSWORD`  | password of that role                          |
| `mail-username`     | `MAIL_USERNAME`      | address of the sending mailbox                 |
| `mail-password`     | `MAIL_PASSWORD`      | password of that mailbox                       |

Values that are not private (ports, database name) are plain `env` entries of the Deployment.
The recipient address gets its own key when the e-mail report is implemented.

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
