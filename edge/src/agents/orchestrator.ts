import type {
  AgentOutcome,
  AgentRequest,
  AgentRequestType,
  AgentResponse,
  AuditReport,
  NoticeCode,
  SafetyEvaluation,
  TriageInput,
} from '../core/contracts/index.ts';
import { classifyTrafficLight, evaluateTriage } from '../core/safety/index.ts';
import {
  type LlmMessage,
  type LlmProvider,
  ProviderConfigError,
  ProviderError,
  ProviderExhaustedError,
} from '../providers/index.ts';
import { ARTIFACT_SCHEMAS, REQUEST_ARTIFACTS } from './artifacts.ts';
import { auditArtifact } from './auditor.ts';
import { NOTICE_MESSAGES } from './messages.ts';
import { dataBlock, SYSTEM_PREAMBLE, sanitizeUserText } from './prompting.ts';
import type { SpecialistAgent, SpecialistContext, SpecialistRegistry } from './registry.ts';

/** Audit attempts per request: the first answer plus one retry with the violations fed back (SAF-7). */
const MAX_AUDIT_ATTEMPTS = 2;

/** A type alias (not an interface) so it is assignable to generic structured-log sinks. */
export type PipelineEvent = {
  readonly type: 'agent_pipeline';
  readonly request_type: AgentRequestType;
  readonly outcome: AgentOutcome;
  readonly attempts: number;
  readonly notice?: NoticeCode;
  readonly provider?: string;
  readonly model?: string;
};

export interface PipelineDeps {
  readonly registry: SpecialistRegistry;
  /** Lazy, so the emergency path never builds (or needs) a provider. May throw `ProviderConfigError`. */
  readonly provider: () => LlmProvider;
  readonly signal?: AbortSignal;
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
  #attempts = 0;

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
    try {
      return await this.#generate(agent, safety);
    } catch (error) {
      if (!isProviderFailure(error)) throw error;
      return this.#fallback(safety, fallbackCode(error), undefined, undefined);
    }
  }

  async #generate(agent: SpecialistAgent, safety: SafetyEvaluation): Promise<PipelineResult> {
    const provider = this.#deps.provider();
    const traffic_light_status = classifyTrafficLight(this.#request.checkin);
    const context: SpecialistContext = { request: this.#request, safety, traffic_light_status };
    const kind = REQUEST_ARTIFACTS[this.#request.type];
    const input: LlmMessage = { role: 'user', content: dataBlock('request', agent.buildInput(context)) };
    let feedback: readonly string[] = [];
    let last: { readonly report: AuditReport; readonly served: Served } | undefined;

    while (this.#attempts < MAX_AUDIT_ATTEMPTS) {
      this.#attempts += 1;
      const messages: LlmMessage[] =
        feedback.length === 0 ? [input] : [input, { role: 'user', content: dataBlock('audit_feedback', { violations: feedback }) }];
      const generated = await provider.generateStructured({
        tier: agent.tier,
        system: `${SYSTEM_PREAMBLE}\n\n${agent.systemPrompt}`,
        messages,
        schema: ARTIFACT_SCHEMAS[kind],
        schemaName: kind.toLowerCase(),
        ...(agent.temperature === undefined ? {} : { temperature: agent.temperature }),
        ...(agent.maxOutputTokens === undefined ? {} : { maxOutputTokens: agent.maxOutputTokens }),
        ...(this.#deps.signal === undefined ? {} : { signal: this.#deps.signal }),
      });
      const report = auditArtifact(kind, generated.data, {
        traffic_light_status,
        required_disclaimers: safety.required_disclaimers,
      });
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
    return this.#fallback(safety, 'AUDIT_REJECTED', last?.report, last?.served);
  }

  #fallback(
    safety: SafetyEvaluation,
    code: NoticeCode,
    report: AuditReport | undefined,
    served: Served | undefined,
  ): PipelineResult {
    return this.#respond({
      outcome: 'FALLBACK',
      request_type: this.#request.type,
      safety,
      ...(report === undefined ? {} : { audit: summary(report) }),
      notice: { code, message: NOTICE_MESSAGES[code] },
      ...served,
    });
  }

  #respond(response: AgentResponse): PipelineResult {
    this.#deps.onEvent?.({
      type: 'agent_pipeline',
      request_type: response.request_type,
      outcome: response.outcome,
      attempts: this.#attempts,
      ...(response.notice === undefined || response.outcome === 'EMERGENCY_REDIRECT' ? {} : { notice: response.notice.code }),
      ...(response.provider === undefined ? {} : { provider: response.provider }),
      ...(response.model === undefined ? {} : { model: response.model }),
    });
    return { kind: 'response', response };
  }
}

/**
 * orchestrator → deterministic triage (SAF-1: an emergency returns at once, with no LLM call) →
 * specialist → auditor (one retry with violations as data) → envelope. A provider failure or a second
 * rejection yields a deterministic fallback with an explanation code, never raw model output (SAF-7).
 * The free-text message is sanitized before triage and before it reaches any model.
 */
export function runAgentPipeline(request: AgentRequest, deps: PipelineDeps): Promise<PipelineResult> {
  const sanitized: AgentRequest =
    request.message === undefined ? request : { ...request, message: sanitizeUserText(request.message) };
  return new Pipeline(sanitized, deps).run();
}
