import { z } from 'zod';
import catalogFile from '../../../../shared/contracts/catalog/exercises.json' with { type: 'json' };
import { ExerciseIdSchema, LoadTagSchema, type Modality, ModalitySchema } from '../contracts/index.ts';
import { NonBlankStringSchema } from '../contracts/primitives.ts';

/** How an exercise is dosed per set: seconds of work (`TIME`) or repetitions (`REPS`). */
export const ExerciseDoseSchema = z.strictObject({
  kind: z.enum(['TIME', 'REPS']),
  amount: z.int().min(1),
});
export type ExerciseDose = z.infer<typeof ExerciseDoseSchema>;

/** The six kinds the movement screen groups exercises by; five are gentle work, only STRENGTH is strength. */
export const ExerciseCategorySchema = z.enum(['RELAXATION', 'BREATHING', 'MEDITATION', 'PELVIC_FLOOR', 'STRETCHING', 'STRENGTH']);
export type ExerciseCategory = z.infer<typeof ExerciseCategorySchema>;

/**
 * One curated entry (P6-S1). `target` and `summary` are English and only steer the trainer model; the
 * apps render names and posture cues from their own es-ES strings keyed by `id`.
 */
export const CatalogExerciseSchema = z.strictObject({
  id: ExerciseIdSchema,
  modality: ModalitySchema,
  category: ExerciseCategorySchema,
  load_tags: z.array(LoadTagSchema),
  target: NonBlankStringSchema,
  summary: NonBlankStringSchema,
  dose: ExerciseDoseSchema,
  default_sets: z.int().min(1),
  max_sets: z.int().min(1),
  rest_seconds: z.int().min(0),
  video_ref: NonBlankStringSchema,
});
export type CatalogExercise = z.infer<typeof CatalogExerciseSchema>;

/** `shared/contracts/catalog/exercises.json`: the single source of truth on every side. */
export const ExerciseCatalogFileSchema = z
  .strictObject({
    catalog_version: z.literal('1'),
    notes: z.string(),
    exercises: z.array(CatalogExerciseSchema).min(1),
    default_sessions: z.strictObject({
      GENTLE: z.array(ExerciseIdSchema).min(1),
      STRENGTH: z.array(ExerciseIdSchema).min(1),
    }),
  })
  .superRefine((file, ctx) => {
    const byId = new Map<string, CatalogExercise>();
    for (const [index, entry] of file.exercises.entries()) {
      if (byId.has(entry.id)) ctx.addIssue({ code: 'custom', path: ['exercises', index, 'id'], message: 'duplicate id' });
      byId.set(entry.id, entry);
      if ((entry.category === 'STRENGTH') !== (entry.modality === 'STRENGTH')) {
        ctx.addIssue({ code: 'custom', path: ['exercises', index, 'category'], message: 'category does not match modality' });
      }
      if (entry.default_sets > entry.max_sets) {
        ctx.addIssue({ code: 'custom', path: ['exercises', index, 'default_sets'], message: 'above max_sets' });
      }
    }
    for (const modality of ModalitySchema.options) {
      const session = file.default_sessions[modality];
      for (const [index, id] of session.entries()) {
        const path = ['default_sessions', modality, index];
        if (byId.get(id)?.modality !== modality) ctx.addIssue({ code: 'custom', path, message: `not a ${modality} catalog id` });
        if (session.indexOf(id) !== index) ctx.addIssue({ code: 'custom', path, message: 'repeated id' });
      }
    }
  });

export interface ExerciseCatalog {
  readonly exercises: readonly CatalogExercise[];
  readonly byId: ReadonlyMap<string, CatalogExercise>;
  /** The deterministic session per modality: the offline default and the auditor's safe fallback. */
  readonly default_sessions: Readonly<Record<Modality, readonly string[]>>;
}

/** Parses and indexes a catalog file; throws when it breaks the schema or its cross-field rules. */
export function loadExerciseCatalog(raw: unknown): ExerciseCatalog {
  const file = ExerciseCatalogFileSchema.parse(raw);
  return {
    exercises: file.exercises,
    byId: new Map(file.exercises.map((entry) => [entry.id, entry])),
    default_sessions: file.default_sessions,
  };
}

/** The catalog bundled into the Worker (a JSON import esbuild inlines), validated once at module load. */
export const EXERCISE_CATALOG: ExerciseCatalog = loadExerciseCatalog(catalogFile);
