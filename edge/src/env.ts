import type { ProviderEnv } from './providers/index.ts';

/**
 * Worker bindings. Vars live in `wrangler.jsonc`; secrets (`*_API_KEY`, `INSTALL_SIGNING_SECRET`) come
 * from `wrangler secret put` or, locally, the git-ignored root `.env`. Every secret is optional so a
 * provider is enabled by setting only its key; the gateway fails closed when its own secret is missing.
 */
export interface Env extends ProviderEnv {
  /** HMAC key (>= 32 chars) for anonymous install tokens. */
  readonly INSTALL_SIGNING_SECRET?: string;
  /** Workers Rate Limiting binding per install id (`ratelimits` in `wrangler.jsonc`). */
  readonly RATE_LIMITER?: RateLimit;
  /** Workers Rate Limiting binding per client IP, for `/v1/install` and `/v1/agent`. */
  readonly IP_RATE_LIMITER?: RateLimit;
  /** Data controller named on the legal pages (`/legal/*`). Without it, or with it blank, they answer 503. */
  readonly LEGAL_CONTROLLER_NAME?: string;
  /** Contact address shown on the legal pages. Without it, or with it blank, they answer 503. */
  readonly LEGAL_CONTACT_EMAIL?: string;
}
