import type { AgentRequest, AgentRequestType, SafetyEvaluation, TrafficLightStatus } from '../core/contracts/index.ts';
import type { LlmTier } from '../providers/index.ts';
import { NUTRITION_PLANNER, NUTRITION_REPLACER } from './planner.ts';

/** What a specialist sees: the sanitized request plus deterministic server-side safety results. */
export interface SpecialistContext {
  readonly request: AgentRequest;
  readonly safety: SafetyEvaluation;
  readonly traffic_light_status: TrafficLightStatus;
}

/**
 * A specialist agent (Phases 5–7: nutrition, workout, supplements). It never calls the provider itself:
 * the orchestrator does, with the artifact schema of `requestType`, and audits the result.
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
 * Production specialists: the nutrition planner (Phase 5) in plan and replace mode. Workout (Phase 6) and
 * supplements (Phase 7) register here; until then the gateway answers `unsupported_request_type`.
 */
export const PRODUCTION_SPECIALISTS: readonly SpecialistAgent[] = [NUTRITION_PLANNER, NUTRITION_REPLACER];
