# Morning e-mail report

## Delivery

- Sent every day at **07:00 Europe/Warsaw**.
- Over SMTP with implicit TLS (port 465 by default).
- Sender and recipient addresses come from the Kubernetes Secret. They are never written in this
  repository, which is public.
- An evening summary is a possible second e-mail, switched on by configuration; not part of the MVP.
- The recipient address is configuration, not code.
- SMTP credentials come from a Kubernetes Secret (`MAIL_*` variables, see README).

## Content (planned)

1. Yesterday: progress made per challenge, challenges completed, new challenges available.
2. Today: per active challenge the required pace, ordered by risk of not finishing.
3. Warnings: challenges that can no longer be finished, Garmin login expired, sync failures.

## Open questions

- SMTP host name of the mailbox (the owner provides it at deployment time).
