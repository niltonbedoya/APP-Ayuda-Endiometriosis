import type {
  AgentOutcome,
  AgentRequest,
  AgentRequestType,
  AgentResponse,
  AuditReport,
  NoticeCode,
  TriageInput,
  WeeklyNutritionPlan,
} from '../core/contracts/index.ts';
import { classifyTrafficLight, evaluateTriage } from '../core/safety/index.ts';
import {
  type LlmMessage,
  type LlmProvider,
  ProviderConfigError,
  ProviderError,
  ProviderExhaustedError,
} from '../providers/index.ts';
import { ARTIFACT_SCHEMAS, type ArtifactKind, REQUEST_ARTIFACTS } from './artifacts.ts';
import { type AuditContext, auditArtifact, auditedEcho, pickRejection } from './auditor.ts';
import type { MenuReplacement } from './menu-consensus.ts';
import { NOTICE_MESSAGES } from './messages.ts';
import { planDayCount } from './planner.ts';
import { dataBlock, SYSTEM_PREAMBLE, sanitizeUserText } from './prompting.ts';
import {
  DEFAULT_MIN_ATTEMPT_MS,
  type SpecialistAgent,
  type SpecialistContext,
  type SpecialistRegistry,
} from './registry.ts';

/** Audit attempts per request: the first answer plus one retry with the violations fed back (SAF-7). */
const MAX_AUDIT_ATTEMPTS = 2;

/** A type alias (not an interface) so it is assignable to generic structured-log sinks. */
export type PipelineEvent = {
  readonly type: 'agent_pipeline';
  readonly request_type: AgentRequestType;
  /**
   * Absent for an emergency: a red flag is health data, so the emergency outcome and its notice are not logged
   * (PRIV-1). The event shape still differs from other runs (no outcome, no attempts), so Workers Logs access and
   * retention must stay restricted (docs/launch/dpia.md).
   */
  readonly outcome?: Exclude<AgentOutcome, 'EMERGENCY_REDIRECT'>;
  readonly attempts: number;
  readonly notice?: NoticeCode;
  readonly provider?: string;
  readonly model?: string;
  /** Set when a composer's deterministic safe artifact failed its own audit and was dropped from a fallback. */
  readonly fallback_rejected?: true;
};

export interface PipelineDeps {
  readonly registry: SpecialistRegistry;
  /** Lazy, so the emergency path never builds (or needs) a provider. May throw `ProviderConfigError`. */
  readonly provider: () => LlmProvider;
  readonly signal?: AbortSignal;
  /** Absolute deadline (epoch ms) behind `signal`: attempts are sized to it and futile retries skipped. */
  readonly deadlineAt?: number;
  /** Clock for `deadlineAt`; defaults to `Date.now`. */
  readonly now?: () => number;
  readonly onEvent?: (event: PipelineEvent) => void;
}

export type PipelineResult =
  | { readonly kind: 'response'; readonly response: AgentResponse }
  | { readonly kind: 'unsupported_request_type'; readonly type: AgentRequestType };

interface Served {
  readonly provider: string;
  readonly model: string;
}

function summary(report: AuditReport): NonNullable<AgentResponse['audit']> {
  const { payload: _payload, ...rest } = report;
  return rest;
}

function triageInput(request: AgentRequest): TriageInput {
  return {
    checkin: request.checkin,
    ...(request.profile === undefined ? {} : { profile: request.profile }),
    ...(request.message === undefined ? {} : { message: request.message }),
  };
}

/** The plan a `NUTRITION_REPLACE` must keep; the contract guarantees both fields for that type. */
function menuReplacement(request: AgentRequest): MenuReplacement | undefined {
  if (request.type !== 'NUTRITION_REPLACE') return undefined;
  const { current_plan, replace_target } = request;
  if (current_plan === undefined || replace_target === undefined) {
    throw new TypeError('NUTRITION_REPLACE needs current_plan and replace_target (AgentRequestSchema)');
  }
  return { current_plan, target: replace_target };
}

function fallbackCode(error: ProviderError | ProviderExhaustedError | ProviderConfigError): NoticeCode {
  if (error instanceof ProviderExhaustedError) {
    return error.lastKind === 'invalid_output' ? 'INVALID_MODEL_OUTPUT' : 'PROVIDER_UNAVAILABLE';
  }
  return error instanceof ProviderError && error.kind === 'invalid_output' ? 'INVALID_MODEL_OUTPUT' : 'PROVIDER_UNAVAILABLE';
}

function isProviderFailure(error: unknown): error is ProviderError | ProviderExhaustedError | ProviderConfigError {
  return error instanceof ProviderError || error instanceof ProviderExhaustedError || error instanceof ProviderConfigError;
}

class Pipeline {
  readonly #request: AgentRequest;
  readonly #deps: PipelineDeps;
  /** Set after triage (SAF-1 runs first, whatever the request), before any provider work. */
  #replacement: MenuReplacement | undefined;
  #attempts = 0;
  #fallbackRejected = false;

  constructor(request: AgentRequest, deps: PipelineDeps) {
    this.#request = request;
    this.#deps = deps;
  }

  async run(): Promise<PipelineResult> {
    const safety = evaluateTriage(triageInput(this.#request));
    if (safety.status === 'EMERGENCY_REDIRECT') {
      return this.#respond({
        outcome: 'EMERGENCY_REDIRECT',
        request_type: this.#request.type,
        safety,
        notice: { code: 'EMERGENCY_REDIRECT', message: NOTICE_MESSAGES.EMERGENCY_REDIRECT },
      });
    }
    const agent = this.#deps.registry.get(this.#request.type);
    if (agent === undefined) return { kind: 'unsupported_request_type', type: this.#request.type };
    this.#replacement = menuReplacement(this.#request);
    const context: SpecialistContext = {
      request: this.#request,
      safety,
      traffic_light_status: classifyTrafficLight(this.#request.checkin),
    };
    try {
      return await this.#generate(agent, context);
    } catch (error) {
      if (!isProviderFailure(error)) throw error;
      return this.#fallback(agent, context, fallbackCode(error), undefined, undefined);
    }
  }

  #auditContext({ safety, traffic_light_status }: SpecialistContext): AuditContext {
    return {
      traffic_light_status,
      required_disclaimers: safety.required_disclaimers,
      replacement: this.#replacement,
      day_count: this.#request.type === 'NUTRITION_PLAN' ? planDayCount(this.#request) : undefined,
      pregnant: this.#request.profile?.pregnant ?? false,
    };
  }

  /** A composing specialist's answer is checked against its pick schema, then composed and audited. */
  #audit(agent: SpecialistAgent, kind: ArtifactKind, output: unknown, context: SpecialistContext): AuditReport {
    const { composer } = agent;
    if (composer === undefined) return auditArtifact(kind, output, this.#auditContext(context));
    return pickRejection(composer.schema, output) ?? auditArtifact(kind, composer.compose(output, context), this.#auditContext(context));
  }

  async #generate(agent: SpecialistAgent, context: SpecialistContext): Promise<PipelineResult> {
    const provider = this.#deps.provider();
    const { safety } = context;
    const kind = REQUEST_ARTIFACTS[this.#request.type];
    const input: LlmMessage = { role: 'user', content: dataBlock('request', agent.buildInput(context)) };
    let feedback: readonly string[] = [];
    let last: { readonly report: AuditReport; readonly served: Served } | undefined;

    const { deadlineAt } = this.#deps;
    const now = this.#deps.now ?? (() => Date.now());
    const minAttemptMs = agent.minAttemptMs ?? DEFAULT_MIN_ATTEMPT_MS;

    while (this.#attempts < MAX_AUDIT_ATTEMPTS) {
      // An audit retry that cannot finish before the deadline is skipped: straight to the safe fallback.
      if (this.#attempts > 0 && deadlineAt !== undefined && deadlineAt - now() < minAttemptMs) break;
      this.#attempts += 1;
      const messages: LlmMessage[] =
        feedback.length === 0 ? [input] : [input, { role: 'user', content: dataBlock('audit_feedback', { violations: feedback }) }];
      const generated = await provider.generateStructured({
        tier: agent.tier,
        system: `${SYSTEM_PREAMBLE}\n\n${agent.systemPrompt}`,
        messages,
        schema: agent.composer?.schema ?? ARTIFACT_SCHEMAS[kind],
        schemaName: agent.composer?.schemaName ?? kind.toLowerCase(),
        ...(agent.temperature === undefined ? {} : { temperature: agent.temperature }),
        ...(agent.maxOutputTokens === undefined ? {} : { maxOutputTokens: agent.maxOutputTokens }),
        ...(agent.callTimeoutMs === undefined ? {} : { timeoutMs: agent.callTimeoutMs }),
        ...(deadlineAt === undefined ? {} : { deadlineAt, minAttemptMs }),
        ...(this.#deps.signal === undefined ? {} : { signal: this.#deps.signal }),
      });
      const report = this.#audit(agent, kind, generated.data, context);
      const served = { provider: generated.provider, model: generated.model };
      if (report.status === 'APPROVED') {
        return this.#respond({
          outcome: 'COMPLETED',
          request_type: this.#request.type,
          safety,
          result: report.payload,
          audit: summary(report),
          ...served,
        });
      }
      last = { report, served };
      feedback = [...report.contract_violations, ...report.safety_violations];
    }
    return this.#fallback(agent, context, 'AUDIT_REJECTED', last?.report, last?.served);
  }

  /**
   * What a fallback carries, if anything. A replace that cannot be completed keeps the user's plan (nothing
   * changes but the recomputed list), unless that plan fails the edge's own contract or dose audit (SAF-6):
   * then nothing is echoed. A composing specialist carries its deterministic safe artifact, audited first.
   */
  #fallbackResult(agent: SpecialistAgent, context: SpecialistContext): unknown {
    if (this.#replacement !== undefined) return auditedEcho(this.#replacement.current_plan);
    if (agent.composer === undefined) return undefined;
    const kind = REQUEST_ARTIFACTS[this.#request.type];
    const report = auditArtifact(kind, agent.composer.fallback(context), this.#auditContext(context));
    if (report.status === 'APPROVED') return report.payload;
    this.#fallbackRejected = true;
    return undefined;
  }

  #fallback(
    agent: SpecialistAgent,
    context: SpecialistContext,
    code: NoticeCode,
    report: AuditReport | undefined,
    served: Served | undefined,
  ): PipelineResult {
    const result = this.#fallbackResult(agent, context);
    return this.#respond({
      outcome: 'FALLBACK',
      request_type: this.#request.type,
      safety: context.safety,
      ...(result === undefined ? {} : { result }),
      ...(report === undefined ? {} : { audit: summary(report) }),
      notice: { code, message: NOTICE_MESSAGES[code] },
      ...served,
    });
  }

  #respond(response: AgentResponse): PipelineResult {
    const { outcome } = response;
    this.#deps.onEvent?.({
      type: 'agent_pipeline',
      request_type: response.request_type,
      ...(outcome === 'EMERGENCY_REDIRECT' ? {} : { outcome }),
      attempts: this.#attempts,
      ...(response.notice === undefined || outcome === 'EMERGENCY_REDIRECT' ? {} : { notice: response.notice.code }),
      ...(response.provider === undefined ? {} : { provider: response.provider }),
      ...(response.model === undefined ? {} : { model: response.model }),
      ...(this.#fallbackRejected ? { fallback_rejected: true as const } : {}),
    });
    return { kind: 'response', response };
  }
}

/**
 * orchestrator → deterministic triage (SAF-1: an emergency returns at once, with no LLM call) →
 * specialist → auditor (one retry with violations as data) → envelope. A provider failure or a second
 * rejection yields a deterministic fallback with an explanation code, never raw model output (SAF-7); for
 * `NUTRITION_REPLACE` the fallback carries the current plan unchanged (menu consensus) when it passes the
 * dose audit. With `deadlineAt`, an audit retry with less than the agent's `minAttemptMs` left is skipped.
 * The free-text message is sanitized before triage and before it reaches any model, and so is every string
 * of a client `current_plan` (`sanitizedPlan`).
 */
export function runAgentPipeline(request: AgentRequest, deps: PipelineDeps): Promise<PipelineResult> {
  const sanitized: AgentRequest = {
    ...request,
    ...(request.message === undefined ? {} : { message: sanitizeUserText(request.message) }),
    ...(request.current_plan === undefined ? {} : { current_plan: sanitizedPlan(request.current_plan) }),
  };
  return new Pipeline(sanitized, deps).run();
}

/** Plan strings are already bounded by the contract, so hygiene must not truncate them. */
function planText(text: string): string {
  return sanitizeUserText(text, Number.POSITIVE_INFINITY);
}

/**
 * The app's plan with the message hygiene (OWASP LLM01) applied to every string it carries: meal and
 * ingredient names, tags, seasonality notes and grocery lines. It reaches the planner prompt, the menu
 * consensus audit and the fallback echo in this form, so all three agree. Clean text (NFC, no invisible or
 * control characters, single spaces, trimmed) comes out unchanged, so the grocery keys and parity hold.
 */
function sanitizedPlan(plan: WeeklyNutritionPlan): WeeklyNutritionPlan {
  return {
    ...plan,
    days: plan.days.map((day) => ({
      ...day,
      meals: day.meals.map((meal) => ({
        ...meal,
        name: planText(meal.name),
        ingredients: meal.ingredients.map((ingredient) => ({ ...ingredient, name: planText(ingredient.name) })),
        microbiota_tags: meal.microbiota_tags.map(planText),
      })),
    })),
    grocery_list: plan.grocery_list.map((line) => ({
      ...line,
      item: planText(line.item),
      display_name: planText(line.display_name),
      sources: line.sources.map(planText),
    })),
    seasonality_notes: plan.seasonality_notes.map(planText),
  };
}
