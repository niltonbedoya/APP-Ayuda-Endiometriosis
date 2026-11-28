import type { LoadTag, Modality, TrafficLightStatus } from '../contracts/index.ts';
import type { CatalogExercise, ExerciseCatalog } from '../workout/catalog.ts';
import { sortedUnique } from './text.ts';

/** The part of a prescription the workout gate reads; `WorkoutPrescription` satisfies it. */
export interface GatedPrescription {
  readonly modality: Modality;
  readonly exercises: ReadonlyArray<{ readonly name: string; readonly load_tags: readonly LoadTag[] }>;
}

/** rules-v1 §5: RED days are restorative, YELLOW and GREEN allow progressive strength. */
export function modalityFor(status: TrafficLightStatus): Modality {
  return status === 'RED' ? 'RESTORATIVE' : 'STRENGTH';
}

/** SAF-3 gate: sorted unique violation codes; an empty list means the prescription is allowed. */
export function workoutViolations(prescription: GatedPrescription, status: TrafficLightStatus): string[] {
  if (status !== 'RED') return [];
  const violations: string[] = [];
  if (prescription.modality === 'STRENGTH') violations.push('STRENGTH_ON_RED');
  for (const exercise of prescription.exercises) {
    if (exercise.load_tags.length > 0) violations.push(`FORBIDDEN_LOAD_ON_RED:${exercise.name}`);
  }
  return sortedUnique(violations);
}

/** Catalog load tags that exclude an exercise when `profile.pregnant` is true (P6-S3). */
export const PREGNANCY_EXCLUDED_LOADS: ReadonlySet<LoadTag> = new Set(['HEAVY_LOAD', 'HIGH_INTRA_ABDOMINAL_PRESSURE']);

/** True when a catalog entry carries a load tag that pregnancy excludes. */
export function isPregnancyExcluded(entry: Pick<CatalogExercise, 'load_tags'>): boolean {
  return entry.load_tags.some((tag) => PREGNANCY_EXCLUDED_LOADS.has(tag));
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
  /** Sorted unique violation codes; empty means the prescription is allowed. */
  readonly violations: string[];
  /** The exercises in order, with `load_tags` and `video_ref` taken from the catalog for known ids. */
  readonly exercises: E[];
}

/**
 * P6-S3 catalog gate, the same on edge and device: the modality must be the one `status` selects, every id
 * must be a catalog id of that modality, used once, within `max_sets` and, in pregnancy, free of
 * heavy-load and hyperpressure tags. Load tags and video refs are never trusted from the prescription:
 * they are overwritten from the catalog, then the SAF-3 `workoutViolations` gate runs on the result. An
 * unknown id keeps its own tags and video ref and skips the other per-exercise checks.
 */
export function catalogGate<E extends CatalogGatedExercise>(
  prescription: { readonly modality: Modality; readonly exercises: readonly E[] },
  status: TrafficLightStatus,
  pregnant: boolean,
  catalog: Pick<ExerciseCatalog, 'byId'>,
): CatalogGateResult<E> {
  const violations: string[] = [];
  if (prescription.modality !== modalityFor(status)) violations.push('MODALITY_MISMATCH');
  const seen = new Set<string>();
  const exercises = prescription.exercises.map((exercise): E => {
    const id = exercise.exercise_id;
    const entry = catalog.byId.get(id);
    if (entry === undefined) {
      violations.push(`UNKNOWN_EXERCISE:${id}`);
      return exercise;
    }
    if (entry.modality !== prescription.modality) violations.push(`CATALOG_MODALITY:${id}`);
    if (exercise.sets !== undefined && exercise.sets > entry.max_sets) violations.push(`SETS_ABOVE_CATALOG:${id}`);
    if (pregnant && isPregnancyExcluded(entry)) violations.push(`PREGNANCY_LOAD:${id}`);
    if (seen.has(id)) violations.push(`DUPLICATE_EXERCISE:${id}`);
    seen.add(id);
    return { ...exercise, load_tags: [...entry.load_tags], video_ref: entry.video_ref };
  });
  violations.push(...workoutViolations({ modality: prescription.modality, exercises }, status));
  return { violations: sortedUnique(violations), exercises };
}
