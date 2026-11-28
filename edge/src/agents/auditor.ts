import type {
  AuditReport,
  Disclaimer,
  SupplementFactSheet,
  TrafficLightStatus,
  WeeklyNutritionPlan,
  WorkoutPrescription,
} from '../core/contracts/index.ts';
import { groceryParityViolations, workoutViolations } from '../core/safety/index.ts';
import { normalizeText, sortedUnique } from '../core/safety/text.ts';
import { ARTIFACT_SCHEMAS, type ArtifactKind } from './artifacts.ts';
import { type MenuReplacement, menuConsensusViolations, withRecomputedGroceries } from './menu-consensus.ts';
import { planStructureViolations } from './plan-structure.ts';
import { foldLookalikes } from './prompting.ts';
import { DISCLAIMER_TERMS, DOSE_PATTERNS } from './safety-patterns.ts';

/** What the auditor needs besides the artifact; both come from deterministic server-side rules. */
export interface AuditContext {
  readonly traffic_light_status: TrafficLightStatus;
  readonly required_disclaimers: readonly Disclaimer[];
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

/** SAF-6: `DOSE_LANGUAGE:<rule>:<json path>` for every string in `value` that reads as a dosing instruction. */
export function doseLanguageViolations(value: unknown): string[] {
  const violations: string[] = [];
  for (const [path, text] of stringLeaves(value)) {
    const normalized = normalizeText(foldLookalikes(text));
    for (const [rule, pattern] of DOSE_PATTERNS) {
      if (pattern.test(normalized)) violations.push(`DOSE_LANGUAGE:${rule}:${path}`);
    }
  }
  return sortedUnique(violations);
}

/** SAF-5: every required disclaimer topic must be mentioned in the disclaimer or the warnings. */
function disclaimerViolations(sheet: SupplementFactSheet, required: readonly Disclaimer[]): string[] {
  const text = normalizeText([sheet.mandatory_disclaimer, ...sheet.warnings].join(' '));
  return sortedUnique(
    required
      .filter((code) => !DISCLAIMER_TERMS[code].some((term) => term.test(text)))
      .map((code) => `MISSING_DISCLAIMER:${code}`),
  );
}

interface KindAudit {
  readonly artifact: unknown;
  /** Menu consensus and the contract re-checked on the recomputed artifact; reported as contract violations. */
  readonly contract: readonly string[];
  readonly violations: readonly string[];
  readonly parity: boolean;
}

/**
 * Kind-specific rules. Nutrition plans get their grocery list recomputed (SAF-4): an LLM list is never kept;
 * on a replacement the app's list only carries `checked` over, and menu consensus applies; on a new plan
 * the requested day structure applies.
 */
function auditKind(kind: ArtifactKind, data: unknown, context: AuditContext): KindAudit {
  switch (kind) {
    case 'WEEKLY_NUTRITION_PLAN': {
      const { replacement, day_count } = context;
      // A replacement keeps the accepted plan's seasonality_notes, copied deterministically (they describe the
      // whole plan, not the target meal); the copy is still held to the dose-language audit below.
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
    case 'WORKOUT_PRESCRIPTION':
      return {
        artifact: data,
        contract: [],
        violations: workoutViolations(data as WorkoutPrescription, context.traffic_light_status),
        parity: false,
      };
    case 'SUPPLEMENT_FACT_SHEET':
      return {
        artifact: data,
        contract: [],
        violations: disclaimerViolations(data as SupplementFactSheet, context.required_disclaimers),
        parity: false,
      };
  }
}

/**
 * The auditor gate (SAF-7), pure and deterministic: Zod contract, then dose language (SAF-6) on every
 * string, then the kind's rules (SAF-3 workout gate, SAF-4 grocery recomputation, SAF-5 disclaimers) and,
 * for a replacement, menu consensus (`MENU_CONSENSUS:<path>` contract violations) or, for a new plan, its
 * day structure (`PLAN_STRUCTURE:<path>` contract violations).
 * `payload` is the audited artifact only when approved, otherwise `null`: rejected output is never
 * passed on. `atomic_parity_verified` is `false` for kinds without a grocery list.
 */
/** `<path>:<zod issue code>` for every contract issue of `value`; empty when it parses. */
function contractViolations(kind: ArtifactKind, value: unknown): string[] {
  const parsed = ARTIFACT_SCHEMAS[kind].safeParse(value);
  return parsed.success ? [] : sortedUnique(parsed.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`));
}

/**
 * The client's own plan as a replace fallback may echo it (R1): grocery list recomputed (SAF-4, `checked`
 * kept), then held to the same contract and dose-language audit (SAF-6) as any artifact. `undefined`
 * when it fails, so the fallback carries no `result`.
 */
export function auditedEcho(plan: WeeklyNutritionPlan): WeeklyNutritionPlan | undefined {
  const echo = withRecomputedGroceries(plan, plan.grocery_list);
  const clean = contractViolations('WEEKLY_NUTRITION_PLAN', echo).length === 0 && doseLanguageViolations(echo).length === 0;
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
  const safety_violations = sortedUnique([...doseLanguageViolations(audited.artifact), ...audited.violations]);
  const approved = contract_violations.length === 0 && safety_violations.length === 0;
  return {
    status: approved ? 'APPROVED' : 'REJECTED_WITH_RETRY',
    contract_violations,
    safety_violations,
    atomic_parity_verified: audited.parity,
    payload: approved ? audited.artifact : null,
  };
}
