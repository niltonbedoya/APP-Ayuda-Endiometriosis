import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { ExerciseIdSchema } from '../../src/core/contracts/index.ts';
import { isPregnancyExcluded } from '../../src/core/safety/index.ts';
import { EXERCISE_CATALOG, loadExerciseCatalog } from '../../src/core/workout/index.ts';

/** The shared catalog read from disk, to prove the bundled import is the same file. */
const CATALOG_FILE = resolve(import.meta.dirname, '../../../shared/contracts/catalog/exercises.json');
const raw = JSON.parse(readFileSync(CATALOG_FILE, 'utf8')) as {
  exercises: Array<Record<string, unknown>>;
  default_sessions: Record<string, string[]>;
};

function withExercises(exercises: unknown[]): unknown {
  return { ...raw, exercises };
}

describe('P6-S1 exercise catalog', () => {
  it('bundles exactly the shared catalog file, in order', () => {
    expect(EXERCISE_CATALOG.exercises).toStrictEqual(raw.exercises);
    expect(EXERCISE_CATALOG.default_sessions).toStrictEqual(raw.default_sessions);
  });

  it('holds 9 restorative and 9 strength exercises with valid, unique ids', () => {
    const ids = EXERCISE_CATALOG.exercises.map((entry) => entry.id);
    expect(new Set(ids).size).toBe(ids.length);
    for (const id of ids) expect(ExerciseIdSchema.safeParse(id).success, id).toBe(true);
    expect(EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'RESTORATIVE')).toHaveLength(9);
    expect(EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'STRENGTH')).toHaveLength(9);
  });

  it('indexes every entry by id', () => {
    for (const entry of EXERCISE_CATALOG.exercises) expect(EXERCISE_CATALOG.byId.get(entry.id)).toBe(entry);
    expect(EXERCISE_CATALOG.byId.get('burpees')).toBeUndefined();
  });

  it('has no loaded restorative exercise (SAF-3)', () => {
    const restorative = EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'RESTORATIVE');
    expect(restorative.filter((entry) => entry.load_tags.length > 0)).toStrictEqual([]);
  });

  it('default sessions use known ids of their own modality, none excluded in pregnancy', () => {
    for (const [modality, ids] of Object.entries(EXERCISE_CATALOG.default_sessions)) {
      for (const id of ids) {
        const entry = EXERCISE_CATALOG.byId.get(id);
        expect(entry?.modality, id).toBe(modality);
        expect(entry !== undefined && isPregnancyExcluded(entry), id).toBe(false);
      }
    }
  });

  it('excludes exactly the heavy-load and abdominal-hyperpressure entries in pregnancy', () => {
    const excluded = EXERCISE_CATALOG.exercises.filter(isPregnancyExcluded).map((entry) => entry.id);
    expect(excluded).toStrictEqual(['forearm_plank', 'dumbbell_romanian_deadlift']);
  });

  it.each([
    ['a duplicate id', () => withExercises([raw.exercises[0], raw.exercises[0], ...raw.exercises.slice(1)])],
    ['default_sets above max_sets', () => withExercises([{ ...raw.exercises[0], default_sets: 9 }, ...raw.exercises.slice(1)])],
    ['an unknown key', () => withExercises([{ ...raw.exercises[0], weight_kg: 4 }, ...raw.exercises.slice(1)])],
    [
      'a default session with an id of another modality',
      () => ({ ...raw, default_sessions: { ...raw.default_sessions, RESTORATIVE: ['glute_bridge'] } }),
    ],
    [
      'a default session with an unknown id',
      () => ({ ...raw, default_sessions: { ...raw.default_sessions, STRENGTH: ['burpees'] } }),
    ],
    [
      'a default session with a repeated id',
      () => ({ ...raw, default_sessions: { ...raw.default_sessions, STRENGTH: ['glute_bridge', 'glute_bridge'] } }),
    ],
    ['an unsupported catalog version', () => ({ ...raw, catalog_version: '2' })],
  ])('refuses to load a catalog with %s', (_label, build) => {
    expect(() => loadExerciseCatalog(build())).toThrow();
  });
});
