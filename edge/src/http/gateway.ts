import {
  createSpecialistRegistry,
  PLANNER_DEADLINE_MS,
  PLANNER_REQUEST_TYPES,
  PRODUCTION_SPECIALISTS,
  runAgentPipeline,
  type SpecialistRegistry,
} from '../agents/index.ts';
import { AgentRequestSchema } from '../core/contracts/index.ts';
import type { Env } from '../env.ts';
import { isLegalPath, legalPage } from '../legal/index.ts';
import { createProviderFromEnv, type LlmProvider } from '../providers/index.ts';
import { bodyLimitFor, MAX_REPLACE_BODY_BYTES, readJsonBody } from './body.ts';
import { INSTALL_SECRET_MIN_LENGTH, issueInstallToken, verifyInstallToken } from './install-token.ts';
import { bindingRateLimiter, type RateLimiter } from './rate-limit.ts';
import { errorResponse, json } from './responses.ts';

export type LogEvent = Readonly<Record<string, unknown>>;

export interface GatewayDeps {
  /** Per install id. Defaults to the `RATE_LIMITER` binding; when neither exists `/v1/*` fails closed with 503. */
  readonly rateLimiter?: RateLimiter | undefined;
  /** Per client IP. Defaults to the `IP_RATE_LIMITER` binding; when neither exists `/v1/*` fails closed with 503. */
  readonly ipRateLimiter?: RateLimiter | undefined;
  /**
   * Overall budget for one non-planner agent request (default `AGENT_DEADLINE_MS`); past it the pipeline
   * answers with its deterministic fallback.
   */
  readonly deadlineMs?: number;
  /** Overall budget for a planner request (`NUTRITION_PLAN`, `NUTRITION_REPLACE`); default `PLANNER_DEADLINE_MS`. */
  readonly plannerDeadlineMs?: number;
  /** Injected for tests; defaults to `AbortSignal.timeout`. */
  readonly timeoutSignal?: (ms: number) => AbortSignal;
  /** Clock for deadline arithmetic and install-token issue and expiry; defaults to `Date.now`. */
  readonly now?: () => number;
  readonly registry?: SpecialistRegistry;
  /** Lazy provider factory; defaults to the chain configured in `env`. */
  readonly provider?: () => LlmProvider;
  /** Structured telemetry sink. Events carry codes and ids only, never user text or keys. */
  readonly log?: (event: LogEvent) => void;
}

const RETRY_AFTER_SECONDS = '60';
/**
 * Deadline of every non-planner route: below typical mobile client timeouts, so the app receives the
 * fallback envelope instead of a timeout. Planner routes use `PLANNER_DEADLINE_MS` (120 s).
 */
export const AGENT_DEADLINE_MS = 30_000;
const ROUTES: Readonly<Record<string, string>> = { '/health': 'GET', '/v1/install': 'POST', '/v1/agent': 'POST' };

const defaultLog = (event: LogEvent): void => console.log(JSON.stringify(event));
const productionRegistry = createSpecialistRegistry(PRODUCTION_SPECIALISTS);

interface Context {
  readonly env: Env;
  readonly rateLimiter: RateLimiter | undefined;
  readonly ipRateLimiter: RateLimiter | undefined;
  readonly deadlineMs: number;
  readonly plannerDeadlineMs: number;
  readonly timeoutSignal: (ms: number) => AbortSignal;
  readonly now: () => number;
  readonly registry: SpecialistRegistry;
  readonly provider: () => LlmProvider;
  readonly log: (event: LogEvent) => void;
}

function signingSecret(env: Env): string | undefined {
  const secret = env.INSTALL_SIGNING_SECRET;
  return secret !== undefined && secret.length >= INSTALL_SECRET_MIN_LENGTH ? secret : undefined;
}

function bearerToken(request: Request): string | undefined {
  const match = /^Bearer ([^\s]+)$/.exec(request.headers.get('authorization') ?? '');
  return match?.[1];
}

interface Limiters {
  readonly perInstall: RateLimiter;
  readonly perIp: RateLimiter;
}

/** The client IP is used only as a transient rate-limit key and is never stored or logged. */
function clientIp(request: Request): string {
  return request.headers.get('cf-connecting-ip') ?? 'unknown';
}

function rateLimited(): Response {
  return errorResponse('rate_limited', { 'retry-after': RETRY_AFTER_SECONDS });
}

async function install(request: Request, context: Context, secret: string, limiters: Limiters): Promise<Response> {
  if (!(await limiters.perIp.allow(`install:${clientIp(request)}`))) return rateLimited();
  context.log({ type: 'install_issued' });
  return json({ install_token: await issueInstallToken(secret, crypto.randomUUID(), context.now()) }, 201);
}

async function agent(request: Request, context: Context, secret: string, limiters: Limiters): Promise<Response> {
  const token = bearerToken(request);
  // Expired, future-dated and pre-expiry (no issue time) tokens get the same 401: the apps install again, once.
  const installId = token === undefined ? null : await verifyInstallToken(secret, token, context.now());
  if (installId === null) return errorResponse('unauthorized', { 'www-authenticate': 'Bearer' });
  if (!(await limiters.perInstall.allow(`agent:${installId}`))) return rateLimited();
  // Minting fresh install tokens must not reset the budget, so the client IP is limited too.
  if (!(await limiters.perIp.allow(`agent:${clientIp(request)}`))) return rateLimited();
  // Read up to the largest cap, then hold every type but NUTRITION_REPLACE to 32 KiB before validating.
  const body = await readJsonBody(request, MAX_REPLACE_BODY_BYTES);
  if (!body.ok) return errorResponse(body.error);
  if (body.size > bodyLimitFor(body.value)) return errorResponse('payload_too_large');
  const parsed = AgentRequestSchema.safeParse(body.value);
  if (!parsed.success) {
    // Paths and codes only: values (possibly identity data) are never echoed.
    const issues = parsed.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`);
    return errorResponse('invalid_request', {}, { issues });
  }
  const deadline = PLANNER_REQUEST_TYPES.has(parsed.data.type) ? context.plannerDeadlineMs : context.deadlineMs;
  const outcome = await runAgentPipeline(parsed.data, {
    registry: context.registry,
    provider: context.provider,
    signal: AbortSignal.any([request.signal, context.timeoutSignal(deadline)]),
    deadlineAt: context.now() + deadline,
    now: context.now,
    onEvent: context.log,
  });
  if (outcome.kind === 'unsupported_request_type') return errorResponse('unsupported_request_type');
  return json(outcome.response);
}

async function route(request: Request, context: Context): Promise<Response> {
  const { pathname } = new URL(request.url);
  // Every CORS preflight is refused. The public legal pages are static HTML for a browser (a top-level GET sends no
  // Origin, and they carry no CORS header, so another site still cannot read them); every other route is the API.
  if (request.method === 'OPTIONS') return errorResponse('origin_not_allowed');
  if (isLegalPath(pathname)) return legalPage(request, context.env);
  // Native apps send no Origin; any browser request to the API is refused.
  if (request.headers.has('origin')) return errorResponse('origin_not_allowed');
  const method = ROUTES[pathname];
  if (method === undefined) return errorResponse('not_found');
  if (request.method !== method) return errorResponse('method_not_allowed', { allow: method });
  if (pathname === '/health') return json({ status: 'ok' });

  const secret = signingSecret(context.env);
  const { rateLimiter: perInstall, ipRateLimiter: perIp } = context;
  if (secret === undefined || perInstall === undefined || perIp === undefined) return errorResponse('service_unavailable');
  const limiters: Limiters = { perInstall, perIp };
  return pathname === '/v1/install' ? install(request, context, secret, limiters) : agent(request, context, secret, limiters);
}

/** Edge gateway entry point: routing, security checks and the agent pipeline. */
export async function handleRequest(request: Request, env: Env, deps: GatewayDeps = {}): Promise<Response> {
  const context: Context = {
    env,
    rateLimiter: deps.rateLimiter ?? (env.RATE_LIMITER === undefined ? undefined : bindingRateLimiter(env.RATE_LIMITER)),
    ipRateLimiter:
      deps.ipRateLimiter ?? (env.IP_RATE_LIMITER === undefined ? undefined : bindingRateLimiter(env.IP_RATE_LIMITER)),
    deadlineMs: deps.deadlineMs ?? AGENT_DEADLINE_MS,
    plannerDeadlineMs: deps.plannerDeadlineMs ?? PLANNER_DEADLINE_MS,
    timeoutSignal: deps.timeoutSignal ?? ((ms) => AbortSignal.timeout(ms)),
    now: deps.now ?? (() => Date.now()),
    registry: deps.registry ?? productionRegistry,
    provider: deps.provider ?? (() => createProviderFromEnv(env, { fetch: (url, init) => fetch(url, init) })),
    log: deps.log ?? defaultLog,
  };
  try {
    return await route(request, context);
  } catch (error) {
    const route = new URL(request.url).pathname;
    context.log({ type: 'unhandled_error', route, error: error instanceof Error ? error.name : 'unknown' });
    return errorResponse('internal_error');
  }
}
