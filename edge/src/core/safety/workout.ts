import type { LoadTag, Modality, TrafficLightStatus } from '../contracts/index.ts';
import type { ExerciseCatalog } from '../workout/catalog.ts';
import { sortedUnique } from './text.ts';

/** The part of a plan the workout gate reads; `WorkoutPlan` satisfies it. */
export interface GatedPlan {
  readonly modality: Modality;
  readonly exercises: ReadonlyArray<{ readonly name: string; readonly load_tags: readonly LoadTag[] }>;
}

/** rules-v2 §5: RED days are gentle, YELLOW and GREEN allow progressive strength. */
export function modalityFor(status: TrafficLightStatus): Modality {
  return status === 'RED' ? 'GENTLE' : 'STRENGTH';
}

/** WEL-2 gate: sorted unique violation codes; an empty list means the plan is allowed. */
export function workoutViolations(plan: GatedPlan, status: TrafficLightStatus): string[] {
  if (status !== 'RED') return [];
  const violations: string[] = [];
  if (plan.modality === 'STRENGTH') violations.push('STRENGTH_ON_RED');
  for (const exercise of plan.exercises) {
    if (exercise.load_tags.length > 0) violations.push(`FORBIDDEN_LOAD_ON_RED:${exercise.name}`);
  }
  return sortedUnique(violations);
}

/** The part of an exercise the catalog gate reads or overwrites; `Exercise` satisfies it. */
export interface CatalogGatedExercise {
  readonly exercise_id: string;
  readonly name: string;
  readonly sets?: number | undefined;
  readonly load_tags: readonly LoadTag[];
  readonly video_ref: string;
}

export interface CatalogGateResult<E extends CatalogGatedExercise> {
  /** Sorted unique violation codes; empty means the plan is allowed. */
  readonly violations: string[];
  /** The exercises in order, with `load_tags` and `video_ref` taken from the catalog for known ids. */
  readonly exercises: E[];
}

/**
 * P6-S3 catalog gate, the same on edge and device: the modality must be the one `status` selects, every id
 * must be a catalog id of that modality, used once and within `max_sets`. Load tags and video refs are never trusted from the plan:
 * they are overwritten from the catalog, then the WEL-2 `workoutViolations` gate runs on the result. An
 * unknown id keeps its own tags and video ref and skips the other per-exercise checks.
 */
export function catalogGate<E extends CatalogGatedExercise>(
  plan: { readonly modality: Modality; readonly exercises: readonly E[] },
  status: TrafficLightStatus,
  catalog: Pick<ExerciseCatalog, 'byId'>,
): CatalogGateResult<E> {
  const violations: string[] = [];
  if (plan.modality !== modalityFor(status)) violations.push('MODALITY_MISMATCH');
  const seen = new Set<string>();
  const exercises = plan.exercises.map((exercise): E => {
    const id = exercise.exercise_id;
    const entry = catalog.byId.get(id);
    if (entry === undefined) {
      violations.push(`UNKNOWN_EXERCISE:${id}`);
      return exercise;
    }
    if (entry.modality !== plan.modality) violations.push(`CATALOG_MODALITY:${id}`);
    if (exercise.sets !== undefined && exercise.sets > entry.max_sets) violations.push(`SETS_ABOVE_CATALOG:${id}`);
    if (seen.has(id)) violations.push(`DUPLICATE_EXERCISE:${id}`);
    seen.add(id);
    return { ...exercise, load_tags: [...entry.load_tags], video_ref: entry.video_ref };
  });
  violations.push(...workoutViolations({ modality: plan.modality, exercises }, status));
  return { violations: sortedUnique(violations), exercises };
}
