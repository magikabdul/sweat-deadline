# Kubernetes deployment

Target: the owner's home Kubernetes cluster, namespace `krisoo` (exists already and hosts the
owner's other private applications). Manifests are kept in `k8s/` of this repository and applied
by hand with `kubectl apply`. The Deployment, Service and Ingress are added in roadmap step 5.

## Application

- Image: `magikabdul/sweat-deadline:<tag>`, ports 8080 (HTTP) and 8081 (actuator).
- Probes: `/actuator/health/liveness` and `/actuator/health/readiness` on 8081.
- One replica (the scheduler runs in the application).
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
- Database and role for this application: to be created before the first deployment.
- Tables are created only by the Flyway migrations of the application, never by hand.

## Open questions

- Connection from a pod to the database server has not been tested yet.
- Daily backup of the database. None exists today, and lost snapshots cannot be read from Garmin again.
