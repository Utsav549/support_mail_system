# Security design and limitations

This document describes the controls present in the repository and their current verification boundary. The verified local NIPS demonstration does not imply production hardening or protection against arbitrary attacks.

## Keycloak OpenID Connect

Keycloak is the identity provider for the application. The Angular frontend uses `angular-auth-oidc-client` and OpenID Connect Authorization Code Flow with the public `mail-frontend` client. Implicit flow and direct-access password grants are disabled in the realm import. Login and logout redirect through the public HTTPS origin.

The backend is not a password-authentication server. Its local `User` records contain application profile data and an internal/external-user marker, but no password field. Spring form login and HTTP Basic authentication are disabled.

Keycloak owns the authenticated identity email. The local profile update endpoint permits first-name and last-name changes, but it compares the submitted email case-insensitively and rejects a different value without mutating the stored email. JWT provisioning resolves local users case-insensitively by email, so a recreated Keycloak identity with the same email reuses the existing local profile.

Provisioning is request-driven from JWT claims. There is no Keycloak Admin API synchronization, service account, disabled/deleted-user tracking, or automatic removal of a local user when a Keycloak identity is removed.

The realm import and Keycloak `start-dev` bootstrap settings are development-only. Compose requires `KC_BOOTSTRAP_ADMIN_USERNAME` and `KC_BOOTSTRAP_ADMIN_PASSWORD` from the ignored local `.env`; no bootstrap password is embedded in `docker-compose.yml`. The imported demonstration account and locally supplied administrator credentials must be replaced or rotated before any shared or non-coursework deployment.

## JWT API protection

Spring Security configures the backend as an OAuth2 resource server. Bearer JWTs are validated against the configured issuer and Keycloak JWK set. A converter maps the token's email/profile claims to the local application profile. All endpoints require authentication except the explicitly permitted OpenAPI and Swagger paths.

SpringDoc declares a global `bearerAuth` HTTP bearer scheme with JWT format, so protected operations are represented as authenticated in the generated API definition. Runtime verification must confirm the generated JSON and Swagger Authorize control.

Whenever JWT conversion resolves an internal local user, the backend queries for qualifying shared incoming/support mails that lack a MailRecord for that user and creates only the missing unread `TO` records. The exact predicate is `status == SENT AND (externalMessageId != null OR sender.internalUser == false)`. Drafts and private internal sent mail are excluded.

## CORS

The backend accepts a comma-separated list of exact origins through `CORS_ALLOWED_ORIGINS`. The current Compose default is `https://localhost:8443`; the source fallback also includes the Angular development origin. Allowed methods and headers are explicit, and `allowCredentials` is `false`. No wildcard origin or wildcard-origin pattern is configured.

## Network separation

Only the Suricata NIPS publishes host ports: HTTP on `8081` and HTTPS on `8443`. The WAF, PostgreSQL, backend, frontend, Keycloak and SeaweedFS publish no host ports.

| Network | Current members | Purpose |
| --- | --- | --- |
| `nips_waf_transit` | Suricata NIPS, WAF | Dedicated transit path from the public NIPS ports to the unpublished WAF |
| `frontend_proxy` | WAF, frontend | WAF-to-Caddy traffic |
| `app_backend` | WAF, backend | WAF-to-Spring API traffic |
| `database_net` | backend, PostgreSQL | JPA/database traffic |
| `storage_net` | SeaweedFS master, volume, filer, S3 | SeaweedFS cluster traffic |
| `storage_api` | backend, SeaweedFS S3 | Backend attachment API traffic without access to storage internals |
| `keycloak_net` | WAF, backend, Keycloak | Browser proxying and JWK retrieval |
| `mail_egress` | backend | External SMTP/IMAP access |

The application, database, storage cluster, storage API, frontend, and Keycloak networks are declared internal. The backend is also attached to the non-internal `mail_egress` network so it can reach the configured SMTP and IMAP providers. The `nips_waf_transit` network provides the narrowly scoped path between the published NIPS container and the unpublished WAF.

## Web application firewall

The unpublished reverse proxy uses the OWASP ModSecurity Core Rule Set image with the rule engine enabled. Traffic first passes through the inline NIPS and then reaches the WAF, which redirects HTTP to HTTPS and routes frontend, `/api` and Keycloak paths to their internal services. Runtime checks confirmed these routes remained operational after the Suricata blocking demonstration.

The normal Nginx access-log format records the request method and `$uri` path rather than `$request` or `$request_uri`, and strips query/fragment data from the logged referer. It therefore does not persist OIDC codes, state values, token hints, or other query-string values in ordinary access-log entries. ModSecurity audit logging is limited to parts `AHZ`. These are logging controls only: ModSecurity still receives and evaluates the complete original request, including query parameters, before proxying.

No WAF, backend, database, Keycloak or SeaweedFS port is published to the host. Public application access must use the NIPS ports and continue through the WAF; neither control should be bypassed to compensate for startup problems.

## Self-signed development TLS

The WAF is configured for TLS 1.2 and TLS 1.3 and reads its certificate and key through Compose secrets. The supplied certificate configuration covers `localhost`, `127.0.0.1` and `::1`.

This is development TLS. The private key is ignored by Git and must be generated locally, protected from disclosure and replaced for any real deployment. Never print or commit the key.

## Suricata inline NIPS

Suricata 7 runs inline on NFQUEUE 1 rather than using AF_PACKET as a passive peer sensor. The verified packet path is:

```text
Client
  -> Suricata NIPS public ports 8081/8443
  -> iptables DNAT
  -> NFQUEUE 1
  -> Suricata inline accept/drop verdict
  -> iptables MASQUERADE
  -> unpublished ModSecurity WAF
  -> frontend/backend/Keycloak
```

Both HTTP and HTTPS forwarding paths are narrowly scoped to the WAF destination ports. The FORWARD policy is drop, NFQUEUE is configured fail-closed, and the iptables queue rules do not use queue bypass. Alert and drop output is persisted in the Docker-managed `nips_logs` volume.

Runtime evidence established both inspection and blocking:

- SID `1000003` alerted on an HTTP URI containing `nips-test=1`; the request continued normally to the WAF and received the expected redirect.
- SID `1000004` dropped only an HTTP URI containing `nips-block-test=1`; the client timed out, the drop appeared in Suricata logs, and the WAF did not receive the request.
- Normal HTTP redirect, HTTPS frontend, Keycloak discovery, OpenAPI and protected API behaviour remained operational after the drop test.

SIDs `1000003` and `1000004` are harmless, deterministic coursework demonstration rules. They are not production attack signatures and do not establish protection against general attacks. The URI demonstrations use the HTTP entry before its HTTPS redirect; HTTPS payloads remain encrypted until TLS terminates at the WAF.

## Secret handling

- `.env`, `.env.*`, generated private keys, `seaweedfs/s3.json`, logs and build output are ignored.
- `.env.example` contains placeholders only and may be committed.
- `.env.example` documents the required Keycloak bootstrap variables, while their real local values remain only in the ignored `.env`.
- `seaweedfs/s3.example.json` contains matching placeholder credentials; copy it to the ignored `seaweedfs/s3.json` and change both local files together.
- `S3_ACCESS_KEY` and `S3_SECRET_KEY` must match the ignored SeaweedFS S3 identity file.
- Mail, database, S3, Keycloak, token and private-key values must never be pasted into issue reports, command output or screenshots.
- Credentials committed or otherwise disclosed outside this workspace must be rotated; removing a file later does not invalidate an exposed credential.

## Container controls

The backend and frontend Docker images create and use unprivileged application users. Compose drops the default capability set for every service and applies `no-new-privileges`; PostgreSQL initialization, the SeaweedFS entrypoint's ownership repair and user transition, and the inline NIPS add back only their explicitly required capabilities. The backend, frontend, SeaweedFS, and NIPS root filesystems are read-only with explicit writable data volumes and temporary filesystems. PostgreSQL, Keycloak, and the WAF retain writable root filesystems because their vendor startup paths generate runtime files there.

Suricata does not use privileged mode. Compose drops all capabilities and adds back only `NET_ADMIN`, `NET_RAW`, and `DAC_OVERRIDE`, together with `no-new-privileges`. `NET_ADMIN` and `NET_RAW` are required by the image's legacy iptables implementation and the inline NFQUEUE path. `DAC_OVERRIDE` is required to read the vendor classification data and access the existing Docker-managed log volume.

## Attachment authorization boundary

All storage routes require an authenticated JWT. Both attachment downloads and inline image previews verify that the current user is the mail sender or a recorded recipient before loading the stored object.

Browser/API multipart uploads are validated before S3 persistence. Each file is limited to 1,000,000 bytes and must declare one of: `image/jpeg`, `image/png`, `image/gif`, `image/webp`, or `application/pdf`. The inline `/api/images/{filename}` route returns only the four allowed image MIME types; authorized PDFs use `/api/attachments/{path}/download`.

Multipart MIME metadata is supplied by the client. The allowlist is a narrow validation boundary, not content-signature verification, antivirus scanning, or malware analysis.

## Development-only limitations

- Keycloak runs with `start-dev` and locally supplied development bootstrap credentials.
- The frontend certificate is self-signed rather than publicly trusted.
- External SMTP and IMAP security depends on the configured providers; SMTP is currently configured for implicit TLS and IMAP for IMAPS.
- The WAF accepts request bodies up to 10 MB, while the backend independently enforces the narrower 1,000,000-byte per-file attachment limit.
- Compose pins all four SeaweedFS services to image version `4.29`, but the local topology is a single master/volume/filer/S3 stack without production replication or high availability.
- The deterministic Suricata URI rules are demonstration controls, not a production signature set; HTTPS content is not decrypted by Suricata before the WAF.
- Fail-closed NFQUEUE intentionally makes the public path unavailable if no inline verdict provider is attached to queue 1.
- A complete authenticated mail and attachment workflow still requires separate end-to-end verification before submission claims are made.
