# Kubernetes deployment

Target: the owner's home Kubernetes cluster, namespace `krisoo` (exists already and hosts the
owner's other private applications). Everything the application needs is one file,
`k8s/sweat-deadline.yaml` (Deployment, Service, Certificate, Ingress and the backup CronJob), applied
by hand:

```shell
kubectl --context home apply -f k8s/sweat-deadline.yaml
```

The Secret is separate: `k8s/secret.template.yaml` is the schema, the owner's filled-in copy
`k8s/secret.yaml` is applied once and after each change of a key ([credentials.md](credentials.md)).
Never apply the whole `k8s/` directory, it would overwrite the real Secret with the placeholders.
Release and deploy procedure, rollback: [ci-cd.md](ci-cd.md#release-and-deploy).

## Application

- Image: `magikabdul/sweat-deadline:<tag>`, ports 8080 (HTTP) and 8081 (actuator).
- Probes: `/actuator/health/liveness` and `/actuator/health/readiness` on 8081.
- One replica, default rolling update (owner's decision). The new pod starts before the old one
  stops, so for a moment two schedulers and two holders of the Garmin token chain overlap. The
  synchronisation has a minimum interval, but a refresh by both at once could rotate the refresh
  token twice and kill the chain; then a fresh login with `tools/garmin-login` is needed. If this
  ever happens, add `strategy: {type: Recreate}` (a few seconds of downtime on each deploy instead).
- The image tag in `sweat-deadline.yaml` is pinned, never `latest`, and is written only after the
  image of that version was checked on Docker Hub.
- Memory: request 512Mi, limit 1Gi (the JVM takes 75% of the limit as heap; the rest is metaspace,
  threads, Netty buffers). Check the real usage after the first deployment and adjust.
- Time zone: `TZ=Europe/Warsaw` (the image also sets it and contains `tzdata`); the application
  takes the day boundary and cron zone from `sweat-deadline.zone`, not from the pod.
- Health: `/actuator/health` includes the mail server (it connects and logs in on each call), so it
  is DOWN while the mail server or the mail keys are not right. The liveness and readiness probes do
  not include it: the pod stays ready and the UI keeps working without mail.
- `APP_URL` is the UI address linked from the e-mails.
- The evening e-mail is on by default and needs nothing in the manifest; `REPORT_EVENING_ENABLED`
  and `REPORT_EVENING_CRON` change that ([../reports/evening-email.md](../reports/evening-email.md)).
- Logs: host addresses, e-mail addresses and tokens are masked as `***`
  (`src/main/resources/logback-spring.xml`, package `logging`), including the database URL Flyway
  prints at start.
- Reference: the `ristretto` Deployment in the same namespace - non-root user, read-only root
  filesystem with `/tmp` mounted, `automountServiceAccountToken: false`.
- Metrics: the cluster Prometheus already scrapes `krisoo`; a pod opts in with the
  `prometheus.io/scrape`, `prometheus.io/port: "8081"` and `prometheus.io/path` annotations.
- Credentials: [credentials.md](credentials.md).

## Domain and access

- Address: `https://sweat.home.cholewa.dev`, reachable from the home network only. The application
  has no login of its own, so it must not be exposed to the internet before one exists.
- Ingress class `nginx`; TLS ends at the ingress. In `krisoo` each host has its own cert-manager
  Certificate issued by the ClusterIssuer `letsencrypt-dns`.
- DNS: a local A record in Pi-hole pointing to the ingress address, added at deployment time.

## Database

- The owner's local PostgreSQL 17 server in the home network, outside the cluster. This repository is
  public, so its address is not written down here - ask the owner.
- `DATABASE_SSL_MODE=require`: the server supports SSL with a self-signed certificate.
- Database `sweat-deadline` and a role of the same name that owns it: created before the first
  deployment. The host comes from the Secret key `database-host`, so it never appears in git.
- Tables are created only by the Flyway migrations of the application, never by hand.

## Open questions

- Backup: a manual run on 17 December 2026 wrote a dump to the bucket; the scheduled run (03:30) and
  a restore test are still to be seen ([backup.md](backup.md)).

## Status

Version `0.1.0` was deployed at `https://sweat.home.cholewa.dev` on 17 December 2026 and replaced by
`0.2.0` on 18 December (health UP, 31 challenges synchronised), then by `0.3.0` the same day (the UI; health UP,
the four views and the two new units checked against real data). Checked on 0.1.0: pod
ready, the certificate issued, `/actuator/health` UP, Flyway migrated, a pod reaches the database
server, first real Garmin synchronisation, logs free of errors and of tokens. Not yet: a restore
of the backup.

`0.4.0` (the morning e-mail) replaced it on 19 December 2026: migration `V3` applied, health UP
with the mail server included, no addresses in the log, and a test e-mail sent with
`POST /api/report` arrived. The memory use is about 370 MiB against the 1 GiB limit.

`0.5.0` (the evening e-mail, retries) replaced it in December 2026: migration `V4` copies the
deliveries into `report_dispatch` and leaves `report_delivery` in place, so a rollback to `0.4.0`
still works (it does not know the deliveries made since). The scheduled 07:00 send was seen on
20 December; the evening e-mail has gone out at 23:00 since 0.14.0.

`0.6.0` (automatic refresh, the wait for the watch, UI remarks) replaced it on 20 December: migration
`V5` adds two columns to `sync_run`; health UP, the watch upload time read and the first automatic
synchronisation seen. `0.6.1` (only open challenges in "Today and yesterday") follows it. A rollback to `0.5.0` needs one statement first, because it cannot read the
new trigger: `UPDATE sync_run SET trigger = 'SCHEDULED' WHERE trigger = 'AUTOMATIC';`

`0.7.0` (the weekly steps judged by the podium) follows: migration `V6` adds two columns to `challenge`;
a rollback to `0.6.1` needs nothing.

`0.8.0` (the page refreshes itself, the final weekly result) follows: migration `V7` adds one column to
`challenge`; a rollback to `0.7.0` needs nothing.
