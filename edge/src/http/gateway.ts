import {
  createSpecialistRegistry,
  PRODUCTION_SPECIALISTS,
  runAgentPipeline,
  type SpecialistRegistry,
} from '../agents/index.ts';
import { AgentRequestSchema } from '../core/contracts/index.ts';
import type { Env } from '../env.ts';
import { createProviderFromEnv, type LlmProvider } from '../providers/index.ts';
import { readJsonBody } from './body.ts';
import { INSTALL_SECRET_MIN_LENGTH, issueInstallToken, verifyInstallToken } from './install-token.ts';
import { bindingRateLimiter, type RateLimiter } from './rate-limit.ts';
import { errorResponse, json } from './responses.ts';

export type LogEvent = Readonly<Record<string, unknown>>;

export interface GatewayDeps {
  /** Defaults to the `RATE_LIMITER` binding; when neither exists `/v1/*` fails closed with 503. */
  readonly rateLimiter?: RateLimiter | undefined;
  readonly registry?: SpecialistRegistry;
  /** Lazy provider factory; defaults to the chain configured in `env`. */
  readonly provider?: () => LlmProvider;
  /** Structured telemetry sink. Events carry codes and ids only, never user text or keys. */
  readonly log?: (event: LogEvent) => void;
}

const RETRY_AFTER_SECONDS = '60';
const ROUTES: Readonly<Record<string, string>> = { '/health': 'GET', '/v1/install': 'POST', '/v1/agent': 'POST' };

const defaultLog = (event: LogEvent): void => console.log(JSON.stringify(event));
const productionRegistry = createSpecialistRegistry(PRODUCTION_SPECIALISTS);

interface Context {
  readonly env: Env;
  readonly rateLimiter: RateLimiter | undefined;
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

async function install(request: Request, context: Context, secret: string, limiter: RateLimiter): Promise<Response> {
  // The client IP is used only as a transient rate-limit key and is never stored or logged.
  const ip = request.headers.get('cf-connecting-ip') ?? 'unknown';
  if (!(await limiter.allow(`install:${ip}`))) return errorResponse('rate_limited', { 'retry-after': RETRY_AFTER_SECONDS });
  context.log({ type: 'install_issued' });
  return json({ install_token: await issueInstallToken(secret) }, 201);
}

async function agent(request: Request, context: Context, secret: string, limiter: RateLimiter): Promise<Response> {
  const token = bearerToken(request);
  const installId = token === undefined ? null : await verifyInstallToken(secret, token);
  if (installId === null) return errorResponse('unauthorized', { 'www-authenticate': 'Bearer' });
  if (!(await limiter.allow(`agent:${installId}`))) {
    return errorResponse('rate_limited', { 'retry-after': RETRY_AFTER_SECONDS });
  }
  const body = await readJsonBody(request);
  if (!body.ok) return errorResponse(body.error);
  const parsed = AgentRequestSchema.safeParse(body.value);
  if (!parsed.success) {
    // Paths and codes only: values (possibly identity data) are never echoed.
    const issues = parsed.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`);
    return errorResponse('invalid_request', {}, { issues });
  }
  const outcome = await runAgentPipeline(parsed.data, {
    registry: context.registry,
    provider: context.provider,
    signal: request.signal,
    onEvent: context.log,
  });
  if (outcome.kind === 'unsupported_request_type') return errorResponse('unsupported_request_type');
  return json(outcome.response);
}

async function route(request: Request, context: Context): Promise<Response> {
  const { pathname } = new URL(request.url);
  // Native apps send no Origin; any browser request (and every CORS preflight) is refused.
  if (request.headers.has('origin') || request.method === 'OPTIONS') return errorResponse('origin_not_allowed');
  const method = ROUTES[pathname];
  if (method === undefined) return errorResponse('not_found');
  if (request.method !== method) return errorResponse('method_not_allowed', { allow: method });
  if (pathname === '/health') return json({ status: 'ok' });

  const secret = signingSecret(context.env);
  if (secret === undefined || context.rateLimiter === undefined) return errorResponse('service_unavailable');
  return pathname === '/v1/install'
    ? install(request, context, secret, context.rateLimiter)
    : agent(request, context, secret, context.rateLimiter);
}

/** Edge gateway entry point: routing, security checks and the agent pipeline. */
export async function handleRequest(request: Request, env: Env, deps: GatewayDeps = {}): Promise<Response> {
  const context: Context = {
    env,
    rateLimiter: deps.rateLimiter ?? (env.RATE_LIMITER === undefined ? undefined : bindingRateLimiter(env.RATE_LIMITER)),
    registry: deps.registry ?? productionRegistry,
    provider: deps.provider ?? (() => createProviderFromEnv(env, { fetch: (url, init) => fetch(url, init) })),
    log: deps.log ?? defaultLog,
  };
  try {
    return await route(request, context);
  } catch (error) {
    context.log({ type: 'unhandled_error', error: error instanceof Error ? error.name : 'unknown' });
    return errorResponse('internal_error');
  }
}
