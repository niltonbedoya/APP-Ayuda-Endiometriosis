import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createSpecialistRegistry,
  PLANNER_CALL_TIMEOUT_MS,
  PLANNER_DEADLINE_MS,
  PRODUCTION_SPECIALISTS,
} from '../../src/agents/index.ts';
import { AgentResponseSchema } from '../../src/core/contracts/index.ts';
import type { Env } from '../../src/env.ts';
import {
  AGENT_DEADLINE_MS,
  type GatewayDeps,
  handleRequest,
  issueInstallToken,
  MAX_BODY_BYTES,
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
import { checkIn, weeklyNutritionPlan, workoutPrescription } from '../fixtures/contracts.ts';
import { fullWeekPlan, replacementMeal, replaceRequest } from '../fixtures/nutrition.ts';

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
    provider: () => fakeProvider(workoutPrescription),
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
    const res = await handleRequest(
      await agentRequest({ type: 'NUTRITION_PLAN', checkin: { ...checkIn, symptoms: ['SYNCOPE'] } }),
      env,
      gatewayDeps({ registry: createSpecialistRegistry([]), provider }),
    );
    expect(res.status).toBe(200);
    expect(await res.json()).toMatchObject({ outcome: 'EMERGENCY_REDIRECT', notice: { code: 'EMERGENCY_REDIRECT' } });
    expect(provider).not.toHaveBeenCalled();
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
  it('admits a heavy full 7-day current plan within the body limit', async () => {
    const plan = fullWeekPlan();
    const body = { ...replaceRequest, current_plan: plan, replace_target: { day_index: 7, meal_index: 4 } };
    const size = new TextEncoder().encode(JSON.stringify(body)).byteLength;
    expect(size).toBeGreaterThan(32 * 1024);
    expect(size).toBeLessThan(MAX_BODY_BYTES / 1.5);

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

describe('gateway: per-route deadlines (planner 120 s, others 30 s)', () => {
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

  /** A Gemini `fetch` that answers after `replyAfterMs` of fake time, or never; it honours abort. */
  function geminiFetch(replyAfterMs: number | 'never', output: unknown = workoutPrescription) {
    const signals: AbortSignal[] = [];
    let markStarted: () => void = () => undefined;
    const started = new Promise<void>((resolve) => {
      markStarted = resolve;
    });
    const fetch: FetchLike = (_url, init) =>
      new Promise((resolve, reject) => {
        const signal = init.signal;
        if (signal === null || signal === undefined) throw new Error('adapter must forward an AbortSignal');
        signals.push(signal);
        markStarted();
        signal.addEventListener('abort', () => reject(signal.reason), { once: true });
        if (replyAfterMs === 'never') return;
        const body = { candidates: [{ finishReason: 'STOP', content: { parts: [{ text: JSON.stringify(output) }] } }] };
        setTimeout(() => resolve(new Response(JSON.stringify(body), { status: 200 })), replyAfterMs);
      });
    return { fetch, signals, started };
  }

  function chainOver(fetch: FetchLike, perCallTimeouts: number[]): FallbackProvider {
    return new FallbackProvider([createGeminiProvider({ apiKey: 'test-key', models: GEMINI_DEFAULT_MODELS, fetch })], {
      random: () => 0,
      timeoutSignal: (ms) => (perCallTimeouts.push(ms), fakeTimeoutSignal(ms)),
    });
  }

  function track(pending: Promise<Response>) {
    const state = { settled: false };
    const response = pending.then((res) => ((state.settled = true), res));
    return { state, response };
  }

  const plannerBodies = {
    NUTRITION_PLAN: { type: 'NUTRITION_PLAN', checkin: checkIn },
    NUTRITION_REPLACE: replaceRequest,
  } as const;

  it('bounds the planner per-call timeout between the default and the planner deadlines', () => {
    expect(PLANNER_DEADLINE_MS).toBe(120_000);
    expect(PLANNER_CALL_TIMEOUT_MS).toBeGreaterThan(AGENT_DEADLINE_MS);
    expect(PLANNER_CALL_TIMEOUT_MS).toBeLessThan(PLANNER_DEADLINE_MS);
  });

  it('completes a planner request whose provider answers after 31 s', async () => {
    const perCall: number[] = [];
    const script = geminiFetch(31_000, weeklyNutritionPlan);
    const { state, response } = track(
      handleRequest(
        await agentRequest(plannerBodies.NUTRITION_PLAN),
        env,
        gatewayDeps({
          registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS),
          provider: () => chainOver(script.fetch, perCall),
          timeoutSignal: fakeTimeoutSignal,
        }),
      ),
    );
    await script.started;
    await vi.advanceTimersByTimeAsync(30_999);
    expect(state.settled).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    const res = await response;
    expect(res.status).toBe(200);
    expect(AgentResponseSchema.parse(await res.json())).toMatchObject({ outcome: 'COMPLETED', request_type: 'NUTRITION_PLAN' });
    expect(perCall).toStrictEqual([PLANNER_CALL_TIMEOUT_MS]);
    expect(script.signals).toHaveLength(1);
  });

  it.each(['NUTRITION_PLAN', 'NUTRITION_REPLACE'] as const)(
    'falls back on %s at the 120 s planner deadline, cutting the retry short',
    async (type) => {
      const perCall: number[] = [];
      const script = geminiFetch('never');
      const { state, response } = track(
        handleRequest(
          await agentRequest(plannerBodies[type]),
          env,
          gatewayDeps({
            registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS),
            provider: () => chainOver(script.fetch, perCall),
            timeoutSignal: fakeTimeoutSignal,
          }),
        ),
      );
      await script.started;
      await vi.advanceTimersByTimeAsync(PLANNER_DEADLINE_MS - 1);
      expect(state.settled).toBe(false);
      // The first call timed out at 110 s and the chain retried once; the deadline then aborts the retry.
      expect(script.signals).toHaveLength(2);
      expect(script.signals[0]?.aborted).toBe(true);
      expect(script.signals[1]?.aborted).toBe(false);
      await vi.advanceTimersByTimeAsync(1);
      const res = await response;
      expect(AgentResponseSchema.parse(await res.json())).toMatchObject({
        outcome: 'FALLBACK',
        request_type: type,
        notice: { code: 'PROVIDER_UNAVAILABLE' },
      });
      expect(script.signals[1]?.aborted).toBe(true);
      expect(perCall).toStrictEqual([PLANNER_CALL_TIMEOUT_MS, PLANNER_CALL_TIMEOUT_MS]);
      await vi.runAllTimersAsync();
      expect(script.signals).toHaveLength(2);
    },
  );

  it('still falls back on WORKOUT_PLAN at the 30 s deadline', async () => {
    const perCall: number[] = [];
    const script = geminiFetch('never');
    const { state, response } = track(
      handleRequest(
        await agentRequest(validBody),
        env,
        gatewayDeps({ provider: () => chainOver(script.fetch, perCall), timeoutSignal: fakeTimeoutSignal }),
      ),
    );
    await script.started;
    await vi.advanceTimersByTimeAsync(AGENT_DEADLINE_MS - 1);
    expect(state.settled).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    const res = await response;
    expect(AgentResponseSchema.parse(await res.json())).toMatchObject({
      outcome: 'FALLBACK',
      request_type: 'WORKOUT_PLAN',
      notice: { code: 'PROVIDER_UNAVAILABLE' },
    });
    // Non-planner calls keep the chain's default 25 s per-call timeout.
    expect(perCall).toStrictEqual([DEFAULT_TIMEOUT_MS, DEFAULT_TIMEOUT_MS]);
  });
});
