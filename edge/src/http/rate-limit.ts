/** Abuse limit port; production uses the Workers Rate Limiting binding, tests use a fake. */
export interface RateLimiter {
  /** Resolves `true` when the request identified by `key` may proceed. */
  allow(key: string): Promise<boolean>;
}

/** Adapts the `ratelimits` binding declared in `wrangler.jsonc` (`RATE_LIMITER`). */
export function bindingRateLimiter(binding: RateLimit): RateLimiter {
  return { allow: async (key) => (await binding.limit({ key })).success };
}
