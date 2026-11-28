# ADR-0003: Worker configuration and secrets

- Status: accepted (2026-11-28)

The bootstrap spec ignores `wrangler.toml` to keep secrets out of git. Wrangler configuration itself holds no secrets, so the non-secret config is committed as `edge/wrangler.jsonc` (not matched by the ignore rule), while `wrangler.toml`, `.dev.vars` and `.env*` stay ignored. Local development loads keys with `wrangler dev --env-file ../.env` (`agent.cmd dev`); production uses `wrangler secret put <NAME>`.
