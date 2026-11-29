import { z } from 'zod';
import { NonBlankStringSchema } from './primitives.ts';

export const ModalitySchema = z.enum(['GENTLE', 'STRENGTH']);
export type Modality = z.infer<typeof ModalitySchema>;

/** Load markers checked by the workout gate (rules-v2 §5); any of them is forbidden on RED. */
export const LoadTagSchema = z.enum(['HEAVY_LOAD', 'HIGH_INTRA_ABDOMINAL_PRESSURE', 'HIGH_INTENSITY', 'IMPACT']);
export type LoadTag = z.infer<typeof LoadTagSchema>;

/** A curated catalog id (`shared/contracts/catalog/exercises.json`); the apps key names and cues by it. */
export const ExerciseIdSchema = z.string().regex(/^[a-z][a-z0-9_]{1,63}$/);

export const ExerciseSchema = z.strictObject({
  exercise_id: ExerciseIdSchema,
  name: NonBlankStringSchema,
  biomechanical_target: z.string(),
  sets: z.int().min(1).optional(),
  reps_or_duration: z.string(),
  video_ref: z.string(),
  movement_notes: z.string(),
  load_tags: z.array(LoadTagSchema),
});
export type Exercise = z.infer<typeof ExerciseSchema>;

/** Output of the `entrenador_personal` agent. */
export const WorkoutPlanSchema = z.strictObject({
  modality: ModalitySchema,
  exercises: z.array(ExerciseSchema),
  intensity_guidelines: z.array(z.string()),
});
export type WorkoutPlan = z.infer<typeof WorkoutPlanSchema>;
