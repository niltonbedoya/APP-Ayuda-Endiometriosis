import type { AuditReport, TrafficLightStatus, WeeklyNutritionPlan, WorkoutPlan } from '../core/contracts/index.ts';
import type { ZodType } from 'zod';
import { catalogGate, groceryParityViolations } from '../core/safety/index.ts';
import { normalizeText, sortedUnique } from '../core/safety/text.ts';
import { EXERCISE_CATALOG } from '../core/workout/index.ts';
import { ARTIFACT_SCHEMAS, type ArtifactKind } from './artifacts.ts';
import { type MenuReplacement, menuConsensusViolations, withRecomputedGroceries } from './menu-consensus.ts';
import { planStructureViolations } from './plan-structure.ts';
import { foldLookalikes } from './prompting.ts';
import { CONDITION_TERMS, DIAGNOSTIC_TERMS, DOSE_PATTERNS, DRUG_TERMS, SUPPLEMENT_TERMS } from './safety-patterns.ts';

/** What the auditor needs besides the artifact; it comes from deterministic server-side rules. */
export interface AuditContext {
  readonly traffic_light_status: TrafficLightStatus;
  /** Present for `NUTRITION_REPLACE`: the plan the candidate must keep, except for the target meal. */
  readonly replacement?: MenuReplacement | undefined;
  /**
   * Present for `NUTRITION_PLAN`: the day count the planner was asked for (`planDayCount`). The plan must
   * match it, with `day_index` 1..day_count each once and no day without meals (`PLAN_STRUCTURE:<path>`).
   */
  readonly day_count?: number | undefined;
}

function* stringLeaves(value: unknown, path: readonly string[] = []): Generator<readonly [string, string]> {
  if (typeof value === 'string') {
    yield [path.join('.'), value];
  } else if (Array.isArray(value)) {
    for (const [index, item] of value.entries()) yield* stringLeaves(item, [...path, String(index)]);
  } else if (typeof value === 'object' && value !== null) {
    for (const [key, item] of Object.entries(value)) yield* stringLeaves(item, [...path, key]);
  }
}

/** The micro sign and the Greek mu, both read as `u`, so `µg` is the `ug` dose unit and not a space before `g`. */
const MICRO_SIGNS = /[µμ]/g;

/** Every string leaf of `value` with its JSON path, normalized as the WEL-4 and WEL-6 patterns expect. */
function* normalizedLeaves(value: unknown): Generator<readonly [string, string]> {
  for (const [path, text] of stringLeaves(value)) yield [path, normalizeText(foldLookalikes(text).replace(MICRO_SIGNS, 'u'))];
}

/**
 * WEL-4: no supplement, drug or dose is named or recommended, in any form. Every string in `value` (meal and
 * ingredient names, tags, notes, exercise fields) is checked, sorted and unique:
 * - `SUPPLEMENT_TERM:<json path>` when it names a supplement or a dosage form (`SUPPLEMENT_TERMS`);
 * - `DRUG_TERM:<json path>` when it names a drug (`DRUG_TERMS`);
 * - `DOSE_LANGUAGE:<rule>:<json path>` when it reads as a dose (`DOSE_PATTERNS`).
 */
export function supplementDrugDoseViolations(value: unknown): string[] {
  const violations: string[] = [];
  for (const [path, normalized] of normalizedLeaves(value)) {
    if (SUPPLEMENT_TERMS.some((term) => term.test(normalized))) violations.push(`SUPPLEMENT_TERM:${path}`);
    if (DRUG_TERMS.some((term) => term.test(normalized))) violations.push(`DRUG_TERM:${path}`);
    for (const [rule, pattern] of DOSE_PATTERNS) {
      if (pattern.test(normalized)) violations.push(`DOSE_LANGUAGE:${rule}:${path}`);
    }
  }
  return sortedUnique(violations);
}

/**
 * WEL-6: no disease is named and no diagnostic language is used. Every string in `value` is checked, sorted and
 * unique, like WEL-4:
 * - `CONDITION_TERM:<json path>` when it names a disease or a condition (`CONDITION_TERMS`);
 * - `DIAGNOSTIC_TERM:<json path>` when it uses diagnostic or clinical words (`DIAGNOSTIC_TERMS`): pain, bleeding,
 *   symptoms, flares, risk, triage, prescriptions, therapeutic techniques. Kitchen words such as `brotes de soja`
 *   stay allowed.
 */
export function conditionLanguageViolations(value: unknown): string[] {
  const violations: string[] = [];
  for (const [path, normalized] of normalizedLeaves(value)) {
    if (CONDITION_TERMS.some((term) => term.test(normalized))) violations.push(`CONDITION_TERM:${path}`);
    if (DIAGNOSTIC_TERMS.some((term) => term.test(normalized))) violations.push(`DIAGNOSTIC_TERM:${path}`);
  }
  return sortedUnique(violations);
}

/** Every wellness-language violation of `value`: WEL-4 (supplements, drugs, doses) and WEL-6 (conditions, diagnosis). */
function languageViolations(value: unknown): string[] {
  return [...supplementDrugDoseViolations(value), ...conditionLanguageViolations(value)];
}

interface KindAudit {
  readonly artifact: unknown;
  /** Menu consensus and the contract re-checked on the recomputed artifact; reported as contract violations. */
  readonly contract: readonly string[];
  readonly violations: readonly string[];
  readonly parity: boolean;
}

/**
 * Kind-specific rules. Nutrition plans get their grocery list recomputed (WEL-3): an LLM list is never kept;
 * on a replacement the app's list only carries `checked` over, and menu consensus applies; on a new plan
 * the requested day structure applies.
 */
function auditKind(kind: ArtifactKind, data: unknown, context: AuditContext): KindAudit {
  switch (kind) {
    case 'WEEKLY_NUTRITION_PLAN': {
      const { replacement, day_count } = context;
      // A replacement keeps the accepted plan's seasonality_notes, copied deterministically (they describe the
      // whole plan, not the target meal); the copy is still held to the WEL-4 and WEL-6 audit below.
      const plan: WeeklyNutritionPlan = replacement === undefined
        ? (data as WeeklyNutritionPlan)
        : { ...(data as WeeklyNutritionPlan), seasonality_notes: replacement.current_plan.seasonality_notes };
      const artifact = withRecomputedGroceries(plan, replacement?.current_plan.grocery_list);
      return {
        artifact,
        contract: [
          ...(replacement === undefined ? [] : menuConsensusViolations(replacement, plan)),
          ...(day_count === undefined ? [] : planStructureViolations(plan, day_count)),
          // The recomputed list is checked too; MAX_GROCERY_ITEMS fits the largest plan the other bounds allow.
          ...contractViolations('WEEKLY_NUTRITION_PLAN', artifact),
        ],
        violations: [],
        parity: groceryParityViolations(artifact.days, artifact.grocery_list).length === 0,
      };
    }
    case 'WORKOUT_PLAN': {
      // P6-S3: the catalog gate, which also runs the WEL-2 gate on the catalog's load tags. The artifact
      // passed on is the normalized one: load_tags and video_ref always come from the catalog.
      const plan = data as WorkoutPlan;
      const gated = catalogGate(plan, context.traffic_light_status, EXERCISE_CATALOG);
      return {
        artifact: { ...plan, exercises: gated.exercises },
        contract: [],
        violations: gated.violations,
        parity: false,
      };
    }
  }
}

/**
 * The auditor gate (WEL-5), pure and deterministic: Zod contract, then no supplement, drug or dose (WEL-4) and no
 * disease or diagnostic language (WEL-6) on every string, then the kind's rules (P6-S3 catalog gate with the WEL-2 workout gate, WEL-3 grocery
 * recomputation) and, for a replacement, menu consensus (`MENU_CONSENSUS:<path>` contract
 * violations) or, for a new plan, its day structure (`PLAN_STRUCTURE:<path>` contract violations).
 * `payload` is the audited artifact only when approved, otherwise `null`: rejected output is never
 * passed on. `atomic_parity_verified` is `false` for kinds without a grocery list.
 */
/** `<path>:<zod issue code>` for every issue of `value` against `schema`; empty when it parses. */
function schemaViolations(schema: ZodType, value: unknown): string[] {
  const parsed = schema.safeParse(value);
  return parsed.success ? [] : sortedUnique(parsed.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`));
}

function contractViolations(kind: ArtifactKind, value: unknown): string[] {
  return schemaViolations(ARTIFACT_SCHEMAS[kind], value);
}

/**
 * For a composed artifact (P6-S4): the rejection of a model answer that breaks its pick schema, reported
 * like any contract violation so it is fed back for the audit retry; `undefined` when the answer parses.
 */
export function pickRejection(schema: ZodType, output: unknown): AuditReport | undefined {
  const contract_violations = schemaViolations(schema, output);
  if (contract_violations.length === 0) return undefined;
  return { status: 'REJECTED_WITH_RETRY', contract_violations, safety_violations: [], atomic_parity_verified: false, payload: null };
}

/**
 * The client's own plan as a replace fallback may echo it (R1): grocery list recomputed (WEL-3, `checked`
 * kept), then held to the same contract and WEL-4 and WEL-6 audit as any artifact. `undefined`
 * when it fails, so the fallback carries no `result`.
 */
export function auditedEcho(plan: WeeklyNutritionPlan): WeeklyNutritionPlan | undefined {
  const echo = withRecomputedGroceries(plan, plan.grocery_list);
  const clean = contractViolations('WEEKLY_NUTRITION_PLAN', echo).length === 0 && languageViolations(echo).length === 0;
  return clean ? echo : undefined;
}

export function auditArtifact(kind: ArtifactKind, candidate: unknown, context: AuditContext): AuditReport {
  const parsed = ARTIFACT_SCHEMAS[kind].safeParse(candidate);
  if (!parsed.success) {
    return {
      status: 'REJECTED_WITH_RETRY',
      contract_violations: contractViolations(kind, candidate),
      safety_violations: [],
      atomic_parity_verified: false,
      payload: null,
    };
  }
  const audited = auditKind(kind, parsed.data, context);
  const contract_violations = sortedUnique(audited.contract);
  const safety_violations = sortedUnique([...languageViolations(audited.artifact), ...audited.violations]);
  const approved = contract_violations.length === 0 && safety_violations.length === 0;
  return {
    status: approved ? 'APPROVED' : 'REJECTED_WITH_RETRY',
    contract_violations,
    safety_violations,
    atomic_parity_verified: audited.parity,
    payload: approved ? audited.artifact : null,
  };
}
