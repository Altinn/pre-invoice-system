# syncroot — GitOps deployment to dis-core

Kubernetes manifests for `preinvoicingsystem`, deployed to the `product-preinvoicingsystem`
namespace in Altinn's `dis-core` AKS cluster. This follows the golden path the platform team
described in [Altinn/altinn-platform#3809](https://github.com/Altinn/altinn-platform/issues/3809).

Deployment is **pull-based** (altinn-platform RFC 0001). Nothing in this repository talks to the
cluster:

```
ci.yml            ──▶ ghcr.io/altinn/pre-invoice-system:<tag>     (push to main → also deploys tt02)
                                     │
publish-syncroot.yml ──▶ oci://altinncr.azurecr.io/preinvoicingsystem/syncroot:<env>
                                     │
                            Flux (in dis-core)
                                     │
              product-preinvoicingsystem namespace ──▶ pulls the image via the ACR cache
```

Azure resources are **declared here, not clicked or Terraformed**: the dis-* operators reconcile
the custom resources in `base/preinvoicingsystem/` into a PostgreSQL Flexible Server, a Key
Vault and a managed identity.

## Layout

```
base/preinvoicingsystem/
  applicationidentity.yaml   ApplicationIdentity x2 (app + db admin) -> identity + ServiceAccount
  vault.yaml                 Vault -> Azure Key Vault + a namespaced SecretStore
  external-secrets.yaml      ExternalSecret -> OIDC login parameters as a Kubernetes Secret
  database.yaml              DatabaseServer + Database -> PostgreSQL Flexible Server
  storage.yaml               PVC for the export archive (LG04/PDF/CSV/XLSX)
  deployment.yaml            the application
  service.yaml               ClusterIP
  httproute.yaml             Gateway API route via Traefik
  network-policies.yaml      Linkerd: only Traefik may reach the app port
tt02/   prod/                overlays: image tag, hostname, env tag, server size
```

`tt02` is the test environment and `prod` production — the two the issue asks for. **The folder
name is the OCI artifact tag** the platform team's Flux `Kustomization` must reference, so it has
to match on both sides. If a different cluster is assigned, rename the folder and update the
`environment` choices in `.github/workflows/publish-syncroot.yml` and the `environments` input in
`.github/workflows/syncroot-validate.yml`. Nothing else depends on the name.

## Deploying

**tt02 is deployed automatically.** On every push to `main`, `ci.yml` does three things in order:

1. runs the tests
2. builds and pushes `ghcr.io/altinn/pre-invoice-system:<sha>`
3. calls `publish-syncroot.yml` for `tt02` with that sha (the **Deploy to tt02** job)

The image and the overlays come from the same commit. Flux reconciles within its sync interval. A
failing test or image build stops the deploy.

**prod is deployed by hand.** Run the **Publish syncroot** workflow and choose `prod`.
- Leave **Image tag** empty to deploy the head of `main`.
- Fill it in to pin an older sha, for a rollback. The same works for `tt02`. The next push to
  `main` then moves tt02 forward again.

The empty field resolves to the commit sha of `main`, not the `latest` tag CI also pushes: the
syncroot is reconciled by content, so an artifact that always reads `newTag: latest` is
byte-identical on every deploy and Flux never rolls the Deployment. Since the workflow only runs
on `main`, that sha is also the commit the overlays themselves are built from. Let `ci.yml` finish
on that commit first — nothing here checks that the image exists, and a missing one shows up as
`ImagePullBackOff` in the cluster rather than as a failed workflow.

The overlays keep `newTag: will-be-replaced` in git on purpose; the publish workflow stamps the
real tag in at deploy time, and `syncroot-validate.yml` fails if a real tag is ever committed.

## Before the first deploy

These are prerequisites the platform team and this team have to settle — the manifests are
written so that a missing one fails loudly rather than deploying something subtly wrong.

| What | Who | Status |
|---|---|---|
| GitHub secrets `DIS_SYNCROOT_AZURE_{CLIENT_ID,TENANT_ID,SUBSCRIPTION_ID}` | platform | needed by `publish-syncroot.yml` |
| Flux `OCIRepository` + `Kustomization` in dis-core pointing at `preinvoicingsystem/syncroot` | platform | **configured** in tt02 and prod (prod 2026-12-04) |
| ACR cache rule for `ghcr.io/altinn/pre-invoice-system` | platform | onboarding step |
| Vault secret access — `groupObjectId` is set by each overlay | platform | **configured**, the PIS AKS Admin group for the environment; see below |
| PostgreSQL access and server visibility in the Azure portal | platform | **configured**, Owner in tt02 and Reader in prod for the PIS AKS Admin group; portal visibility in both |
| Entra app registration + the three vault secrets below | platform / Digdir IT | **done** (docs/07 OQ-17) — secrets written into the vault by the environment's PIS AKS Admin group once it is up |
| Role-mapping groups (reader / maintainer / approver) | Digdir IT | **done** — object ids default in `application-prod.yaml` |
| PostgreSQL authentication mode | both | **done** — Entra token auth (docs/07 OQ-16); smoke test on first deploy |
| Externally advertised hostname | platform | **configured** via dis-edge in tt02 and prod, see [Edge](#edge--public-route-through-dis-edge) |
| DWH API access — the app identity needs the `Usage.Read` app role on the DWH API's app registration (`DWH_SCOPE` in `deployment.yaml`) | DWH team | done — tt02 and prod (prod granted 2026-12-08; prod app identity object id `f0daee1e-b231-4462-a4c8-606fd82ccb6f`) |

### Human access to the vault and database

The overlays select the existing Entra group for each environment:

| Environment | Group | Object ID |
|---|---|---|
| `tt02` | `DIS AKS Admin Dev PIS` | `f291ec97-a602-486a-bc44-ed39495b4b6f` |
| `prod` | `DIS AKS Admin Prod PIS` | `82906e56-15f4-49bd-b215-ac9c1c3d01d9` |

Each group receives **Key Vault Secrets Officer** on the application vault through
`Vault.spec.groupObjectId` and server visibility through `DatabaseServer.spec.debugAccess`.
Through `Database.spec.access.principals`, the tt02 group receives **Owner** access for dry-run
investigation (reading, writing and schema changes); the prod group receives **Reader** access
(read-only). The application's identity retains Owner access for Flyway in both environments.

These groups replace `forsystem-vault-admin` and `forsystem-db-admin` in the published overlays.
Merging deploys `tt02`. Publish `prod` by hand to reconcile the changes there.
Group membership is managed separately in `altinn-access-management/Terraform/DIS/{Dev,Prod}`.

### Vault secrets the app expects

`external-secrets.yaml` syncs these out of the Key Vault the `Vault` resource creates. They are
kept in the vault rather than in git so that no plausible-but-wrong tenant or client id can be
committed — see docs/07 OQ-17. They go in **after** the first deploy, once the `Vault` resource
has reconciled and the Key Vault exists; until then the `ExternalSecret` has nothing to sync and
the pod stays in `CreateContainerConfigError`, since `deployment.yaml` references the Secret
without `optional: true`.

| Key in Key Vault | Becomes |
|---|---|
| `oidc-client-id` | `OIDC_CLIENT_ID` |
| `oidc-client-secret` | `OIDC_CLIENT_SECRET` |
| `oidc-issuer-uri` | `OIDC_ISSUER_URI` (e.g. `https://login.microsoftonline.com/<tenant>/v2.0`) |

### PostgreSQL authentication (Entra token — OQ-16, closed)

`dis-pgsql-operator` publishes a **non-secret** ConfigMap named `<Database>-<identityRef>-dis-pgsql`
— here `preinvoicingsystem-preinvoicingsystem-dis-pgsql` — with `host` / `port` / `dbname` /
`user` / `sslmode` / `uri`. The deployment reads it and composes `DB_URL`. There is no password
key: auth is passwordless. `DB_URL` carries `authenticationPluginClassName`, which makes pgjdbc
load the Entra token plugin (`azure-identity-extensions`, a runtime dependency in `pom.xml`) and
present a workload-identity token as the password; Hikari `max-lifetime` is 15 min so connections
recycle inside the token window. `DB_PASSWORD` stays absent — with the plugin set, pgjdbc never
reads it, and local development (`docker compose up`, Testcontainers) keeps ordinary password auth
because nothing outside these manifests sets the URL property. See docs/07 OQ-16.

## Edge — public route through dis-edge

`../edge-syncroot/` is a second syncroot, deployed by Flux to the **dis-edge** cluster. It has the
same layout as this one (`base/` plus `tt02/` and `prod/` overlays, and the folder name is the OCI
tag). It holds no workload, only the public route, which proxies to this syncroot's dis-core route:

```
client ──▶ preinvoicingsystem.<env>.dis.altinn.cloud        (dis-edge, Envoy, ListenerSet dis/https)
              │  Host rewritten, path unchanged
              ▼
           preinvoicingsystem.<env>.dis-core.altinn.cloud   (dis-core, Traefik, httproute.yaml here)
```

```
edge-syncroot/base/preinvoicingsystem/
  httproute.yaml           HTTPRoute: same match as the core route (PathPrefix /), Host rewrite only,
                           90 s request timeout
  backend.yaml             Envoy Backend -> the dis-core name on 443
  backendtlspolicy.yaml    verifies the dis-core certificate against the system CAs
edge-syncroot/tt02/  prod/ overlays: edge hostname, dis-core hostname
```

| Environment | Public hostname (edge) | Upstream (core) |
|---|---|---|
| `tt02` | `preinvoicingsystem.tt02.dis.altinn.cloud` | `preinvoicingsystem.tt02.dis-core.altinn.cloud` |
| `prod` | `preinvoicingsystem.prod.dis.altinn.cloud` | `preinvoicingsystem.prod.dis-core.altinn.cloud` |

The dis-core `HTTPRoute` keeps matching only its dis-core hostname. That is why the edge rewrites
the Host header. If the core hostname changes, change both syncroots together.

The edge route sets a 90 s request timeout. Envoy's default of 15 s cut off "Hent fra datavarehus"
(the app waits up to 60 s for the DWH) with "upstream request timeout" in prod. Keep the edge timeout
longer than the app's slowest request. The dis-core Traefik route sets no response timeout.

Deploy with the **Publish edge syncroot** workflow (`publish-edge-syncroot.yml`) and choose the
environment. It pushes `oci://altinncr.azurecr.io/preinvoicingsystem/edge-syncroot:<env>`. There is
no image tag, and the edge does not need to be republished when the application changes.

The OIDC redirect URI follows the hostname the browser sees. Once users go through the edge, the
Entra app registration needs `https://preinvoicingsystem.<env>.dis.altinn.cloud/login/oauth2/code/*`
as a redirect URI. Because the Host header is rewritten, Spring builds its redirect from the dis-core name
unless it receives the original host (`X-Forwarded-Host`). Verify this on the first tt02 login.

## Known gaps

- **APIM.** The issue puts APIM in front of the UI. `dis-apim-operator`'s `Api` resource requires
  `content` — an OpenAPI document — and this is a server-rendered Thymeleaf UI whose `/api` REST
  surface is future work (docs/02, docs/06). Add `Backend` + `Api` once there is a document to
  import and an APIM product is assigned. The Traefik `HTTPRoute` works in the meantime.
- **Blob archive.** The issue asks for a storage account for export files; the platform team will
  provision it with Terraform until a storage operator ships. The app has only `LocalFileArchive`
  today (docs/02), so the archive is a `managed-csi-premium` PVC. Swapping in the `AzureBlobArchive`
  adapter is an application change, and it is what makes the deployment horizontally scalable —
  the PVC is why `replicas: 1` and `strategy: Recreate`.
- **Role mapping.** `SecurityConfig` maps the ID token's `groups` claim to `LESER` / `FORVALTER` /
  `GODKJENNER`; the three `forsystem-*` group object ids default in `application-prod.yaml`
  (overridable via `OIDC_GRUPPE_*` env vars). Requires the Entra app registration to emit the
  groups claim. A user in none of the groups authenticates with read access only.
- **Telemetry.** Logs go to stdout as ECS JSON and are picked up by the platform. There is no
  OpenTelemetry dependency in `pom.xml`, so no `OTEL_*` wiring here — adding it is an application
  change, not a manifest one.

## Working on the manifests

```bash
kustomize build syncroot/tt02    # render an overlay
kustomize build syncroot/prod
kustomize build edge-syncroot/tt02
kustomize build edge-syncroot/prod

# schema-check a rendered overlay exactly the way CI does
kustomize build syncroot/tt02 | kubeconform -strict -summary \
  -schema-location default \
  -schema-location 'https://raw.githubusercontent.com/datreeio/CRDs-catalog/main/{{.Group}}/{{.ResourceKind}}_{{.ResourceAPIVersion}}.json' \
  -skip 'application.dis.altinn.cloud/v1alpha1/ApplicationIdentity,storage.dis.altinn.cloud/v1alpha1/Database,storage.dis.altinn.cloud/v1alpha1/DatabaseServer,vault.dis.altinn.cloud/v1alpha1/Vault' \
  -
```

All of it runs in CI on every PR touching `syncroot/` or `edge-syncroot/`, via
`syncroot-validate.yml`, for all four overlays.

`kustomize build` only proves the overlay is well-formed YAML, so the rendered output is also
schema-checked. `-strict` makes unknown fields and duplicate keys errors — the failure mode that
otherwise leaves Flux silently stuck in-cluster. There are **no published JSON schemas for the
four `dis-*` CRDs**, so `applicationidentity.yaml`, `vault.yaml` and `database.yaml` are skipped
and reach validation only when the operators reconcile them; everything else (Deployment,
Service, PVC, `HTTPRoute`, `ExternalSecret`, Linkerd policy) is validated here.
