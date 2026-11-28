import type { AgentRequest, AgentRequestType, SafetyEvaluation, TrafficLightStatus } from '../core/contracts/index.ts';
import type { ZodType } from 'zod';
import type { LlmTier } from '../providers/index.ts';
import { NUTRITION_PLANNER, NUTRITION_REPLACER } from './planner.ts';
import { WORKOUT_TRAINER } from './trainer.ts';

/** What a specialist sees: the sanitized request plus deterministic server-side safety results. */
export interface SpecialistContext {
  readonly request: AgentRequest;
  readonly safety: SafetyEvaluation;
  readonly traffic_light_status: TrafficLightStatus;
}

/**
 * For a specialist whose model answers a small pick schema instead of the artifact (the trainer, P6-S4):
 * the edge composes the artifact deterministically, so no free model text reaches the response.
 */
export interface ArtifactComposer {
  /** What the model answers; the provider decodes against it and the orchestrator re-checks it. */
  readonly schema: ZodType;
  /** Tool / schema name sent to the provider: `[A-Za-z0-9_-]{1,64}`. */
  readonly schemaName: string;
  /** The artifact candidate built from a `schema`-valid answer; the auditor gates it like any artifact. */
  compose(output: unknown, context: SpecialistContext): unknown;
  /** The deterministic safe artifact a fallback carries; it is audited before it is sent. */
  fallback(context: SpecialistContext): unknown;
}

/**
 * A specialist agent (Phases 5–7: nutrition, workout, supplements). It never calls the provider itself:
 * the orchestrator does, with the artifact schema of `requestType` (or the composer's pick schema), and
 * audits the result.
 */
export interface SpecialistAgent {
  readonly requestType: AgentRequestType;
  readonly tier: LlmTier;
  /** Static instructions, never built from user input (user text travels only as delimited data). */
  readonly systemPrompt: string;
  /** The de-identified, JSON-serializable data sent to the model inside a `<request>` block. */
  buildInput(context: SpecialistContext): Readonly<Record<string, unknown>>;
  readonly temperature?: number;
  readonly maxOutputTokens?: number;
  /** Per-call provider timeout for this specialist; the provider chain's default (25 s) when absent. */
  readonly callTimeoutMs?: number;
  /** No retry (provider or audit) starts with less than this left before the deadline; default `DEFAULT_MIN_ATTEMPT_MS`. */
  readonly minAttemptMs?: number;
  /** Present when the model only picks and the edge composes the artifact (see `ArtifactComposer`). */
  readonly composer?: ArtifactComposer;
}

/** Minimum time left for a retry of a non-planner specialist: below 5 s a structured answer rarely arrives. */
export const DEFAULT_MIN_ATTEMPT_MS = 5_000;

export interface SpecialistRegistry {
  get(type: AgentRequestType): SpecialistAgent | undefined;
}

export function createSpecialistRegistry(agents: readonly SpecialistAgent[]): SpecialistRegistry {
  const byType = new Map<AgentRequestType, SpecialistAgent>();
  for (const agent of agents) {
    if (byType.has(agent.requestType)) throw new TypeError(`duplicate specialist for ${agent.requestType}`);
    byType.set(agent.requestType, agent);
  }
  return { get: (type) => byType.get(type) };
}

/**
 * Production specialists: the nutrition planner (Phase 5) in plan and replace mode and the workout trainer
 * (Phase 6). Supplements (Phase 7) register here; until then the gateway answers `unsupported_request_type`.
 */
export const PRODUCTION_SPECIALISTS: readonly SpecialistAgent[] = [NUTRITION_PLANNER, NUTRITION_REPLACER, WORKOUT_TRAINER];
