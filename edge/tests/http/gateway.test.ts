import { createHmac } from 'node:crypto';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createSpecialistRegistry,
  DEFAULT_MIN_ATTEMPT_MS,
  NUTRITION_PLANNER,
  PLANNER_CALL_TIMEOUT_MS,
  PLANNER_DEADLINE_MS,
  PLANNER_MIN_ATTEMPT_MS,
  PRODUCTION_SPECIALISTS,
  type SpecialistRegistry,
} from '../../src/agents/index.ts';
import { AgentRequestSchema, AgentResponseSchema } from '../../src/core/contracts/index.ts';
import type { Env } from '../../src/env.ts';
import {
  AGENT_DEADLINE_MS,
  type GatewayDeps,
  handleRequest,
  INSTALL_TOKEN_TTL_MS,
  issueInstallToken,
  MAX_BODY_BYTES,
  MAX_REPLACE_BODY_BYTES,
  type RateLimiter,
} from '../../src/http/index.ts';
import {
  createGeminiProvider,
  DEFAULT_TIMEOUT_MS,
  FallbackProvider,
  type FetchLike,
  GEMINI_DEFAULT_MODELS,
  type LlmProvider,
  ProviderError,
} from '../../src/providers/index.ts';
import { FAKE_SYSTEM_PROMPT, fakeProvider, fakeSpecialist } from '../fixtures/agents.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { strengthPrescription } from '../fixtures/workout.ts';
import { fullWeekPlan, replacedPlan, replacementMeal, replaceRequest, weekPlan } from '../fixtures/nutrition.ts';

const SECRET = 'a-test-signing-secret-of-at-least-32-chars';
const INSTALL_ID = '3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b';
const env: Env = { INSTALL_SIGNING_SECRET: SECRET };
const BASE = 'https://edge.test';

function allowAll(): RateLimiter & { keys: string[] } {
  const keys: string[] = [];
  return { keys, allow: (key) => (keys.push(key), Promise.resolve(true)) };
}

function gatewayDeps(overrides: Partial<GatewayDeps> = {}): GatewayDeps {
  return {
    rateLimiter: allowAll(),
    ipRateLimiter: allowAll(),
    registry: createSpecialistRegistry([fakeSpecialist('WORKOUT_PLAN')]),
    provider: () => fakeProvider(strengthPrescription),
    log: () => undefined,
    ...overrides,
  };
}

async function agentRequest(
  body: unknown,
  init: { token?: string | null; headers?: Record<string, string>; method?: string } = {},
): Promise<Request> {
  const token = init.token === undefined ? await issueInstallToken(SECRET, INSTALL_ID) : init.token;
  return new Request(`${BASE}/v1/agent`, {
    method: init.method ?? 'POST',
    headers: {
      'content-type': 'application/json',
      ...(token === null ? {} : { authorization: `Bearer ${token}` }),
      ...init.headers,
    },
    body: typeof body === 'string' ? body : JSON.stringify(body),
  });
}

const validBody = { type: 'WORKOUT_PLAN', checkin: checkIn };

const SECURITY_HEADERS = {
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
  'referrer-policy': 'no-referrer',
  'x-frame-options': 'DENY',
  'content-security-policy': "default-src 'none'; frame-ancestors 'none'",
  'strict-transport-security': 'max-age=63072000; includeSubDomains',
};

describe('gateway: install tokens', () => {
  it('issues a verifiable anonymous install token', async () => {
    const limiter = allowAll();
    const res = await handleRequest(
      new Request(`${BASE}/v1/install`, { method: 'POST', headers: { 'cf-connecting-ip': '203.0.113.7' } }),
      env,
      gatewayDeps({ ipRateLimiter: limiter }),
    );
    expect(res.status).toBe(201);
    const { install_token } = (await res.json()) as { install_token: string };
    expect(install_token).toMatch(/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]{43}$/);
    expect(limiter.keys).toStrictEqual(['install:203.0.113.7']);

    const agent = await handleRequest(await agentRequest(validBody, { token: install_token }), env, gatewayDeps());
    expect(agent.status).toBe(200);
  });

  it('fails closed when the signing secret is not configured', async () => {
    const res = await handleRequest(new Request(`${BASE}/v1/install`, { method: 'POST' }), {}, gatewayDeps());
    expect(res.status).toBe(503);
    expect(await res.json()).toStrictEqual({ error: 'service_unavailable' });
    const agent = await handleRequest(await agentRequest(validBody), {}, gatewayDeps());
    expect(agent.status).toBe(503);
  });

  it('fails closed when no rate limiter is bound', async () => {
    const res = await handleRequest(await agentRequest(validBody), env, { ...gatewayDeps(), rateLimiter: undefined });
    expect(res.status).toBe(503);
  });

  it('fails closed when no per-IP rate limiter is bound', async () => {
    const res = await handleRequest(await agentRequest(validBody), env, { ...gatewayDeps(), ipRateLimiter: undefined });
    expect(res.status).toBe(503);
    const install = await handleRequest(new Request(`${BASE}/v1/install`, { method: 'POST' }), env, {
      ...gatewayDeps(),
      ipRateLimiter: undefined,
    });
    expect(install.status).toBe(503);
  });
});

describe('gateway: authentication and abuse limits', () => {
  it.each([
    ['a missing token', null],
    ['a malformed token', 'nope'],
    ['a token from another secret', 'ZmFrZQ.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA'],
  ])('answers 401 for %s', async (_label, token) => {
    const res = await handleRequest(await agentRequest(validBody, { token }), env, gatewayDeps());
    expect(res.status).toBe(401);
    expect(res.headers.get('www-authenticate')).toBe('Bearer');
    expect(await res.json()).toStrictEqual({ error: 'unauthorized' });
  });

  it('answers the same 401 for an expired token or one without an issue time, judged by the gateway clock', async () => {
    const issuedAt = Date.UTC(2026, 10, 1);
    const fresh = await issueInstallToken(SECRET, INSTALL_ID, issuedAt);
    const legacy = `${Buffer.from(INSTALL_ID).toString('base64url')}.${createHmac('sha256', SECRET).update(INSTALL_ID).digest('base64url')}`;
    const at = (ms: number) => gatewayDeps({ now: () => ms });

    const ok = await handleRequest(await agentRequest(validBody, { token: fresh }), env, at(issuedAt + INSTALL_TOKEN_TTL_MS));
    expect(ok.status).toBe(200);
    for (const [token, now] of [
      [fresh, issuedAt + INSTALL_TOKEN_TTL_MS + 1000],
      [legacy, issuedAt],
    ] as const) {
      const res = await handleRequest(await agentRequest(validBody, { token }), env, at(now));
      expect(res.status).toBe(401);
      expect(res.headers.get('www-authenticate')).toBe('Bearer');
      expect(await res.json()).toStrictEqual({ error: 'unauthorized' });
    }
  });

  it('issues tokens stamped with the gateway clock', async () => {
    const issuedAt = Date.UTC(2026, 10, 1);
    const res = await handleRequest(new Request(`${BASE}/v1/install`, { method: 'POST' }), env, gatewayDeps({ now: () => issuedAt }));
    const { install_token } = (await res.json()) as { install_token: string };
    const payload = Buffer.from(install_token.split('.')[0] ?? '', 'base64url').toString('utf8');
    expect(payload).toMatch(new RegExp(`^[0-9a-f-]{36}:${issuedAt / 1000}$`));
  });

  it('rate limits by install id', async () => {
    const keys: string[] = [];
    const limiter: RateLimiter = { allow: (key) => (keys.push(key), Promise.resolve(false)) };
    const res = await handleRequest(await agentRequest(validBody), env, gatewayDeps({ rateLimiter: limiter }));
    expect(res.status).toBe(429);
    expect(res.headers.get('retry-after')).toBe('60');
    expect(keys).toStrictEqual([`agent:${INSTALL_ID}`]);
  });

  it('also rate limits the agent route by client IP, so fresh install tokens do not reset the budget', async () => {
    const perInstall = allowAll();
    const keys: string[] = [];
    const perIp: RateLimiter = { allow: (key) => (keys.push(key), Promise.resolve(false)) };
    const res = await handleRequest(
      await agentRequest(validBody, { headers: { 'cf-connecting-ip': '198.51.100.4' } }),
      env,
      gatewayDeps({ rateLimiter: perInstall, ipRateLimiter: perIp }),
    );
    expect(res.status).toBe(429);
    expect(res.headers.get('retry-after')).toBe('60');
    expect(keys).toStrictEqual(['agent:198.51.100.4']);
    expect(perInstall.keys).toStrictEqual([`agent:${INSTALL_ID}`]);
  });

  it('rejects non-JSON content types', async () => {
    const res = await handleRequest(
      await agentRequest(validBody, { headers: { 'content-type': 'text/plain' } }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(415);
  });

  it('rejects bodies over the size limit, declared or streamed', async () => {
    const big = JSON.stringify({ ...validBody, message: 'a'.repeat(MAX_BODY_BYTES) });
    const streamed = await handleRequest(await agentRequest(big), env, gatewayDeps());
    expect(streamed.status).toBe(413);
    const declared = await handleRequest(
      await agentRequest(validBody, { headers: { 'content-length': String(MAX_BODY_BYTES + 1) } }),
      env,
      gatewayDeps(),
    );
    expect(declared.status).toBe(413);
  });

  it('rejects malformed JSON', async () => {
    const res = await handleRequest(await agentRequest('{"type":'), env, gatewayDeps());
    expect(res.status).toBe(400);
    expect(await res.json()).toStrictEqual({ error: 'invalid_json' });
  });

  it('rejects identity fields without echoing their values (PRIV-2)', async () => {
    const res = await handleRequest(
      await agentRequest({ ...validBody, name: 'Ana Pérez', email: 'ana@example.com' }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(400);
    const text = await res.text();
    expect(JSON.parse(text)).toStrictEqual({ error: 'invalid_request', issues: [':unrecognized_keys'] });
    expect(text).not.toContain('Ana');
    expect(text).not.toContain('example.com');
  });
});

describe('gateway: CORS is closed to browsers', () => {
  it('rejects any request that carries an Origin header', async () => {
    const res = await handleRequest(
      await agentRequest(validBody, { headers: { origin: 'https://evil.example' } }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(403);
    expect(res.headers.get('access-control-allow-origin')).toBeNull();
  });

  it('rejects preflight requests', async () => {
    const res = await handleRequest(
      new Request(`${BASE}/v1/agent`, {
        method: 'OPTIONS',
        headers: { origin: 'https://evil.example', 'access-control-request-method': 'POST' },
      }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(403);
    expect(res.headers.get('access-control-allow-origin')).toBeNull();
    expect(res.headers.get('access-control-allow-methods')).toBeNull();
  });
});

describe('gateway: agent route', () => {
  it('returns the audited envelope without leaking the system prompt', async () => {
    const res = await handleRequest(await agentRequest(validBody), env, gatewayDeps());
    expect(res.status).toBe(200);
    const text = await res.text();
    expect(AgentResponseSchema.parse(JSON.parse(text))).toMatchObject({ outcome: 'COMPLETED', provider: 'gemini' });
    expect(text).not.toContain(FAKE_SYSTEM_PROMPT);
  });

  it('answers 422 unsupported_request_type when no specialist is registered', async () => {
    const res = await handleRequest(
      await agentRequest({ type: 'NUTRITION_PLAN', checkin: checkIn }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(422);
    expect(await res.json()).toStrictEqual({ error: 'unsupported_request_type' });
  });

  it('answers red flags with the emergency envelope even without any provider configured', async () => {
    const provider = vi.fn(() => {
      throw new Error('must not be called');
    });
    const log = vi.fn();
    const res = await handleRequest(
      await agentRequest({ type: 'NUTRITION_PLAN', checkin: { ...checkIn, symptoms: ['SYNCOPE'] } }),
      env,
      gatewayDeps({ registry: createSpecialistRegistry([]), provider, log }),
    );
    expect(res.status).toBe(200);
    expect(await res.json()).toMatchObject({ outcome: 'EMERGENCY_REDIRECT', notice: { code: 'EMERGENCY_REDIRECT' } });
    expect(provider).not.toHaveBeenCalled();
    // The structured log reaches Workers observability: it must not say the request was an emergency.
    expect(log.mock.calls).toStrictEqual([[{ type: 'agent_pipeline', request_type: 'NUTRITION_PLAN', attempts: 0 }]]);
  });

  it('never echoes provider errors', async () => {
    const error = new ProviderError('gemini', 'server_error', 500);
    const res = await handleRequest(
      await agentRequest(validBody),
      env,
      gatewayDeps({ provider: () => fakeProvider(error) }),
    );
    expect(res.status).toBe(200);
    const text = await res.text();
    expect(JSON.parse(text)).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'PROVIDER_UNAVAILABLE' } });
    expect(text).not.toContain(error.message);
  });

  it('hides unexpected failures behind a generic 500', async () => {
    const log = vi.fn();
    const res = await handleRequest(
      await agentRequest(validBody),
      env,
      gatewayDeps({ provider: () => fakeProvider(new RangeError('internal detail')), log }),
    );
    expect(res.status).toBe(500);
    const text = await res.text();
    expect(JSON.parse(text)).toStrictEqual({ error: 'internal_error' });
    expect(text).not.toContain('internal detail');
    expect(log).toHaveBeenCalledWith({ type: 'unhandled_error', route: '/v1/agent', error: 'RangeError' });
  });

  it('returns the deterministic fallback when the pipeline exceeds the gateway deadline', async () => {
    const hanging: LlmProvider = {
      id: 'hanging',
      generateStructured: ({ signal }) =>
        new Promise((_resolve, reject) => {
          signal?.addEventListener('abort', () => reject(new ProviderError('gemini', 'aborted')));
        }),
    };
    const res = await handleRequest(await agentRequest(validBody), env, gatewayDeps({ provider: () => hanging, deadlineMs: 20 }));
    expect(res.status).toBe(200);
    expect(await res.json()).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'PROVIDER_UNAVAILABLE' } });
  });

  it('answers 405 for a known path with the wrong method', async () => {
    const res = await handleRequest(new Request(`${BASE}/v1/agent`, { method: 'GET' }), env, gatewayDeps());
    expect(res.status).toBe(405);
    expect(res.headers.get('allow')).toBe('POST');
  });
});

describe('gateway: security headers', () => {
  it.each([
    ['health', new Request(`${BASE}/health`)],
    ['not found', new Request(`${BASE}/nope`)],
    ['unauthorized', new Request(`${BASE}/v1/agent`, { method: 'POST' })],
  ])('are set on the %s response', async (_label, request) => {
    const res = await handleRequest(request, env, gatewayDeps());
    for (const [name, value] of Object.entries(SECURITY_HEADERS)) {
      expect(res.headers.get(name), name).toBe(value);
    }
    expect(res.headers.get('content-type')).toBe('application/json; charset=utf-8');
  });
});

describe('gateway: deadline through the real provider chain (P5-S6)', () => {
  it('pins a 30 s gateway deadline above the 25 s per-call timeout', () => {
    expect(AGENT_DEADLINE_MS).toBe(30_000);
    expect(DEFAULT_TIMEOUT_MS).toBeLessThan(AGENT_DEADLINE_MS);
  });

  it('aborts the in-flight fetch and answers with the PROVIDER_UNAVAILABLE fallback', async () => {
    const signals: AbortSignal[] = [];
    const hangingFetch: FetchLike = (_url, init) =>
      new Promise((_resolve, reject) => {
        const signal = init.signal;
        if (signal === null || signal === undefined) throw new Error('adapter must forward an AbortSignal');
        signals.push(signal);
        signal.addEventListener('abort', () => reject(signal.reason), { once: true });
      });
    const chain = new FallbackProvider(
      [createGeminiProvider({ apiKey: 'test-key', models: GEMINI_DEFAULT_MODELS, fetch: hangingFetch })],
      { sleep: () => Promise.resolve() },
    );
    const log = vi.fn();

    const res = await handleRequest(
      await agentRequest(validBody),
      env,
      gatewayDeps({ provider: () => chain, deadlineMs: 25, log }),
    );

    expect(res.status).toBe(200);
    expect(AgentResponseSchema.parse(await res.json())).toMatchObject({
      outcome: 'FALLBACK',
      notice: { code: 'PROVIDER_UNAVAILABLE' },
    });
    // One in-flight call, aborted by the gateway deadline; the chain did not retry after the abort.
    expect(signals).toHaveLength(1);
    expect(signals[0]?.aborted).toBe(true);
    expect((signals[0]?.reason as DOMException).name).toBe('TimeoutError');
    expect(log).toHaveBeenCalledWith(expect.objectContaining({ outcome: 'FALLBACK', notice: 'PROVIDER_UNAVAILABLE', attempts: 1 }));
  });
});

describe('gateway: NUTRITION_REPLACE requests (P5-S3)', () => {
  it('admits a realistic full-week replace request under the replace cap, with headroom', async () => {
    const plan = fullWeekPlan();
    const body = { ...replaceRequest, current_plan: plan, replace_target: { day_index: 7, meal_index: 4 } };
    expect(AgentRequestSchema.safeParse(body).success).toBe(true);
    const size = new TextEncoder().encode(JSON.stringify(body)).byteLength;
    expect(size).toBeGreaterThan(MAX_BODY_BYTES);
    expect(size).toBeLessThan(MAX_REPLACE_BODY_BYTES / 1.5);

    const candidate = {
      ...plan,
      days: plan.days.map((day) =>
        day.day_index === 7 ? { ...day, meals: day.meals.map((meal, i) => (i === 4 ? replacementMeal : meal)) } : day,
      ),
    };
    const res = await handleRequest(
      await agentRequest(body),
      env,
      gatewayDeps({ registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS), provider: () => fakeProvider(candidate) }),
    );
    expect(res.status).toBe(200);
    expect(await res.json()).toMatchObject({ outcome: 'COMPLETED', request_type: 'NUTRITION_REPLACE' });
  });

  it('rejects a replace request without its message, by path and code only', async () => {
    const { message: _message, ...body } = replaceRequest;
    const res = await handleRequest(await agentRequest(body), env, gatewayDeps());
    expect(res.status).toBe(400);
    expect(await res.json()).toStrictEqual({ error: 'invalid_request', issues: ['message:custom'] });
  });
});

/** JSON for `value` padded with an unknown `pad` key to exactly `bytes` UTF-8 bytes. */
function paddedBody(value: Record<string, unknown>, bytes: number): string {
  const size = new TextEncoder().encode(JSON.stringify({ ...value, pad: '' })).byteLength;
  return JSON.stringify({ ...value, pad: 'a'.repeat(bytes - size) });
}

describe('gateway: body caps per request type (R1)', () => {
  const replaceDeps = () =>
    gatewayDeps({ registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS), provider: () => fakeProvider(replacedPlan) });

  it('keeps 32 KiB for every type but NUTRITION_REPLACE, which gets 128 KiB', () => {
    expect(MAX_BODY_BYTES).toBe(32 * 1024);
    expect(MAX_REPLACE_BODY_BYTES).toBe(128 * 1024);
  });

  it.each(['NUTRITION_PLAN', 'WORKOUT_PLAN', 'SUPPLEMENT_INFO'] as const)(
    'answers 413 for a %s body over 32 KiB, before validating it',
    async (type) => {
      const at = await handleRequest(await agentRequest(paddedBody({ type, checkin: checkIn }, MAX_BODY_BYTES)), env, gatewayDeps());
      // Within the cap the unknown `pad` key reaches the contract and is rejected there.
      expect(at.status).toBe(400);
      const over = await handleRequest(
        await agentRequest(paddedBody({ type, checkin: checkIn }, MAX_BODY_BYTES + 1)),
        env,
        gatewayDeps(),
      );
      expect(over.status).toBe(413);
      expect(await over.json()).toStrictEqual({ error: 'payload_too_large' });
    },
  );

  it('answers 413 for a non-replace body whose declared length is over 32 KiB', async () => {
    const res = await handleRequest(
      await agentRequest(validBody, { headers: { 'content-length': String(MAX_BODY_BYTES + 1) } }),
      env,
      gatewayDeps(),
    );
    expect(res.status).toBe(413);
  });

  it('answers 413 for a body over 32 KiB that is not a typed object', async () => {
    const res = await handleRequest(await agentRequest(JSON.stringify(['a'.repeat(MAX_BODY_BYTES)])), env, gatewayDeps());
    expect(res.status).toBe(413);
  });

  it('reads a NUTRITION_REPLACE body between 32 KiB and 128 KiB', async () => {
    const res = await handleRequest(await agentRequest(paddedBody({ ...replaceRequest }, MAX_BODY_BYTES * 2)), env, replaceDeps());
    expect(res.status).toBe(400);
    expect(await res.json()).toStrictEqual({ error: 'invalid_request', issues: [':unrecognized_keys'] });
  });

  it('answers 413 for a NUTRITION_REPLACE body over 128 KiB, declared or streamed', async () => {
    const streamed = await handleRequest(
      await agentRequest(paddedBody({ ...replaceRequest }, MAX_REPLACE_BODY_BYTES + 1)),
      env,
      replaceDeps(),
    );
    expect(streamed.status).toBe(413);
    const declared = await handleRequest(
      await agentRequest(replaceRequest, { headers: { 'content-length': String(MAX_REPLACE_BODY_BYTES + 1) } }),
      env,
      replaceDeps(),
    );
    expect(declared.status).toBe(413);
  });
});

describe('gateway: deadline-aware attempts (planner 120 s, others 30 s)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  /** Timeout signals driven by the fake timers, as `AbortSignal.timeout` would abort. */
  function fakeTimeoutSignal(ms: number): AbortSignal {
    const controller = new AbortController();
    setTimeout(() => controller.abort(new DOMException('timed out', 'TimeoutError')), ms);
    return controller.signal;
  }

  type Step = { readonly afterMs: number; readonly reply: unknown } | { readonly afterMs: number; readonly status: number } | 'hang';

  /** A Gemini `fetch` that plays one step per call (the last one repeats) on fake time; it honours abort. */
  function geminiFetch(...steps: Step[]) {
    const signals: AbortSignal[] = [];
    let markStarted: () => void = () => undefined;
    const started = new Promise<void>((resolve) => {
      markStarted = resolve;
    });
    const fetch: FetchLike = (_url, init) =>
      new Promise((resolve, reject) => {
        const signal = init.signal;
        if (signal === null || signal === undefined) throw new Error('adapter must forward an AbortSignal');
        const step = steps[Math.min(signals.length, steps.length - 1)] ?? 'hang';
        signals.push(signal);
        markStarted();
        signal.addEventListener('abort', () => reject(signal.reason), { once: true });
        if (step === 'hang') return;
        const text = 'status' in step ? '{}' : JSON.stringify({
          candidates: [{ finishReason: 'STOP', content: { parts: [{ text: JSON.stringify(step.reply) }] } }],
        });
        const status = 'status' in step ? step.status : 200;
        setTimeout(() => resolve(new Response(text, { status })), step.afterMs);
      });
    return { fetch, signals, started };
  }

  function chainOver(fetch: FetchLike, perCallTimeouts: number[]): FallbackProvider {
    return new FallbackProvider([createGeminiProvider({ apiKey: 'test-key', models: GEMINI_DEFAULT_MODELS, fetch })], {
      random: () => 0,
      timeoutSignal: (ms) => (perCallTimeouts.push(ms), fakeTimeoutSignal(ms)),
    });
  }

  /** Starts a request through `handleRequest`; `state.at` is the fake time it took to answer. */
  async function start(body: unknown, fetch: FetchLike, perCall: number[], registry: SpecialistRegistry) {
    const request = await agentRequest(body);
    const t0 = Date.now();
    const state = { settled: false, at: Number.NaN };
    const response = handleRequest(
      request,
      env,
      gatewayDeps({ registry, provider: () => chainOver(fetch, perCall), timeoutSignal: fakeTimeoutSignal }),
    ).then((res) => {
      state.settled = true;
      state.at = Date.now() - t0;
      return res;
    });
    return { state, response };
  }

  async function envelope(response: Promise<Response>) {
    const res = await response;
    expect(res.status).toBe(200);
    return AgentResponseSchema.parse(await res.json());
  }

  const planners = createSpecialistRegistry(PRODUCTION_SPECIALISTS);
  /** The planner with a longer per-call timeout, to place a first answer late in the deadline. */
  const slowPlanner = (callTimeoutMs: number) => createSpecialistRegistry([{ ...NUTRITION_PLANNER, callTimeoutMs }]);
  const planBody = { type: 'NUTRITION_PLAN', checkin: checkIn } as const;
  const dosingPlan = { ...weekPlan, seasonality_notes: ['Toma 500 mg de cúrcuma al día.'] };

  it('gives one slow planner call most of the deadline and keeps the retry minimum inside it', () => {
    expect(PLANNER_DEADLINE_MS).toBe(120_000);
    expect(PLANNER_CALL_TIMEOUT_MS).toBe(100_000);
    expect(PLANNER_MIN_ATTEMPT_MS).toBe(20_000);
    expect(DEFAULT_MIN_ATTEMPT_MS).toBe(5_000);
    expect(PLANNER_CALL_TIMEOUT_MS).toBeGreaterThan(AGENT_DEADLINE_MS);
    expect(PLANNER_CALL_TIMEOUT_MS + PLANNER_MIN_ATTEMPT_MS).toBeLessThanOrEqual(PLANNER_DEADLINE_MS);
  });

  // 99 s is a slow Anthropic plan with thinking: it must finish, not be cut and replaced by a fallback.
  it.each([31_000, 99_000])('completes a planner request whose provider answers after %i ms', async (afterMs) => {
    const perCall: number[] = [];
    const script = geminiFetch({ afterMs, reply: weekPlan });
    const { state, response } = await start(planBody, script.fetch, perCall, planners);
    await script.started;
    await vi.advanceTimersByTimeAsync(afterMs - 1);
    expect(state.settled).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    expect(await envelope(response)).toMatchObject({ outcome: 'COMPLETED', request_type: 'NUTRITION_PLAN' });
    expect(state.at).toBe(afterMs);
    expect(perCall).toStrictEqual([PLANNER_CALL_TIMEOUT_MS]);
    expect(script.signals).toHaveLength(1);
  });

  it('runs the audit retry with enough time left, its timeout capped by the time left', async () => {
    const perCall: number[] = [];
    const script = geminiFetch({ afterMs: 70_000, reply: dosingPlan }, { afterMs: 40_000, reply: weekPlan });
    const { state, response } = await start(planBody, script.fetch, perCall, slowPlanner(75_000));
    await script.started;
    await vi.advanceTimersByTimeAsync(PLANNER_DEADLINE_MS);
    expect(await envelope(response)).toMatchObject({ outcome: 'COMPLETED' });
    // 120 s - 70 s = 50 s left for the audit retry, below its 75 s per-call timeout.
    expect(perCall).toStrictEqual([75_000, 50_000]);
    expect(state.at).toBe(110_000);
  });

  it('skips the audit retry when less than the planner minimum is left', async () => {
    const perCall: number[] = [];
    const script = geminiFetch({ afterMs: 101_000, reply: dosingPlan });
    const { state, response } = await start(planBody, script.fetch, perCall, slowPlanner(110_000));
    await script.started;
    await vi.advanceTimersByTimeAsync(101_000);
    expect(state.settled).toBe(true);
    expect(state.at).toBe(101_000);
    expect(await envelope(response)).toMatchObject({
      outcome: 'FALLBACK',
      notice: { code: 'AUDIT_REJECTED' },
      audit: { status: 'REJECTED_WITH_RETRY' },
    });
    expect(script.signals).toHaveLength(1);
  });

  it('skips the provider retry when less than the planner minimum is left', async () => {
    const perCall: number[] = [];
    const script = geminiFetch({ afterMs: 101_000, status: 500 }, { afterMs: 1_000, reply: weekPlan });
    const { state, response } = await start(planBody, script.fetch, perCall, slowPlanner(110_000));
    await script.started;
    await vi.advanceTimersByTimeAsync(101_125);
    expect(state.settled).toBe(true);
    expect(state.at).toBe(101_125);
    expect(await envelope(response)).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'PROVIDER_UNAVAILABLE' } });
    expect(script.signals).toHaveLength(1);
  });

  it.each(['NUTRITION_PLAN', 'NUTRITION_REPLACE'] as const)(
    'on %s, falls back after a hung call without a retry that could not finish',
    async (type) => {
      const perCall: number[] = [];
      const script = geminiFetch('hang');
      const { state, response } = await start(type === 'NUTRITION_PLAN' ? planBody : replaceRequest, script.fetch, perCall, planners);
      await script.started;
      await vi.advanceTimersByTimeAsync(PLANNER_CALL_TIMEOUT_MS - 1);
      expect(state.settled).toBe(false);
      await vi.advanceTimersByTimeAsync(PLANNER_DEADLINE_MS);
      expect(await envelope(response)).toMatchObject({
        outcome: 'FALLBACK',
        request_type: type,
        notice: { code: 'PROVIDER_UNAVAILABLE' },
      });
      // 120 s - 100 s - 125 ms backoff is under the 20 s planner minimum, so no retry starts.
      expect(state.at).toBe(PLANNER_CALL_TIMEOUT_MS + 125);
      expect(perCall).toStrictEqual([PLANNER_CALL_TIMEOUT_MS]);
      await vi.runAllTimersAsync();
      expect(script.signals).toHaveLength(1);
    },
  );

  it('falls back on a hung WORKOUT_PLAN within 30 s, with no retry once under 5 s are left', async () => {
    const perCall: number[] = [];
    const script = geminiFetch('hang');
    const { state, response } = await start(validBody, script.fetch, perCall, createSpecialistRegistry([fakeSpecialist('WORKOUT_PLAN')]));
    await script.started;
    await vi.advanceTimersByTimeAsync(AGENT_DEADLINE_MS);
    expect(state.settled).toBe(true);
    expect(state.at).toBe(DEFAULT_TIMEOUT_MS + 125);
    expect(await envelope(response)).toMatchObject({
      outcome: 'FALLBACK',
      request_type: 'WORKOUT_PLAN',
      notice: { code: 'PROVIDER_UNAVAILABLE' },
    });
    expect(perCall).toStrictEqual([DEFAULT_TIMEOUT_MS]);
    expect(script.signals).toHaveLength(1);
  });

  it('still retries a WORKOUT_PLAN failure early in its 30 s deadline', async () => {
    const perCall: number[] = [];
    const script = geminiFetch({ afterMs: 2_000, status: 500 }, { afterMs: 1_000, reply: strengthPrescription });
    const { response } = await start(validBody, script.fetch, perCall, createSpecialistRegistry([fakeSpecialist('WORKOUT_PLAN')]));
    await script.started;
    await vi.advanceTimersByTimeAsync(AGENT_DEADLINE_MS);
    expect(await envelope(response)).toMatchObject({ outcome: 'COMPLETED' });
    expect(perCall).toStrictEqual([DEFAULT_TIMEOUT_MS, DEFAULT_TIMEOUT_MS]);
  });
});
