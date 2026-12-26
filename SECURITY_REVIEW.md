# NIGHTMARE TCYT Website and Backend Security Review
Updated: 2026-12-26

## Scope reviewed
- Static website pages and Owner Dashboard.
- Backend authentication, Owner authorization, card recharge callbacks, SePay webhook processing, payment orders, admin APIs, and MySQL-backed recharge history.
- GitHub Actions syntax checks and Render deployment state.

## Verified protections
- Backend requires `JWT_SECRET`; database connectivity is configured through the MySQL settings handled by `db.js` (for example `MYSQL_URL` or the supported host/user/password fields). No hardcoded fallback secrets are used.
- Owner-only admin APIs apply backend authentication and the server-side Owner allowlist. Hiding the dashboard in the browser is not treated as authorization.
- SePay webhook validation checks a timestamped HMAC-SHA256 signature over the raw request body, rejects stale timestamps, validates the destination account and transfer direction, matches the payment code and exact amount, and records provider transaction IDs with a primary key to prevent replay.
- Card recharge state, callback status, and idempotency are stored in MySQL. Callback signatures are checked, submitted card code/serial hashes are matched for newly submitted transactions, and a conditional database update claims a transaction before granting points.
- Legacy card transaction records, recharge totals, and public recharge history are imported idempotently from the old JSON files when those files are still present on the backend filesystem.
- Admin table output uses DOM text nodes rather than interpolating API values into HTML.

## Remaining risks and limitations
- Login and registration endpoints now use process-local rate limits by IP and normalized username. Limits reset when the backend restarts and are not shared across multiple backend instances; use a shared store if the service is scaled horizontally.
- The website still stores the bearer JWT in `localStorage`. Any future XSS vulnerability could expose an active token. A move to Secure, HttpOnly, SameSite cookies requires coordinated frontend and backend changes.
- A database update and a Minecraft RCON command cannot participate in one atomic transaction. If the RCON command succeeds but the backend loses its connection before recording completion, the card recharge remains in `processing` to prevent a duplicate credit. That case requires Owner review and reconciliation.
- Legacy JSON data can only be imported if the original files still exist when the new backend starts. Data already lost from an ephemeral filesystem cannot be reconstructed from the repository.
- Historical legacy card records do not contain submitted card hashes, so hash matching is applied to new card submissions; legacy records retain their imported state and are not replayed automatically.
- This review does not prove the correctness of external provider account configuration, Render environment values, AuthMe/MySQL production data, or live Minecraft RCON behavior.
- GitHub Pages is static hosting. The browser can show a 404-style page to non-owners, but this is not a server-generated per-user HTTP 404; backend authorization remains the actual security boundary.

## Operational checks
- Backend CI checks JavaScript syntax for the API and supporting scripts.
- Owner Dashboard includes member, bank payment, card recharge, game request, Discord link, wallet transaction, and revenue tabs with search and pagination. Status filters are available for bank payments, card recharges, and game requests.
- Verify the Owner Dashboard using the Owner account after deployment. Do not share passwords or bearer tokens for testing.
