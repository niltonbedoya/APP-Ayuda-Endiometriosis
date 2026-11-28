import type { LoadTag, Modality, TrafficLightStatus } from '../contracts/index.ts';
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
