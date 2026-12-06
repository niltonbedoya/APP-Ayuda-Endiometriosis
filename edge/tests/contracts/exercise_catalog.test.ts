import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { ExerciseIdSchema } from '../../src/core/contracts/index.ts';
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

  it('holds 17 gentle and 9 strength exercises with valid, unique ids', () => {
    const ids = EXERCISE_CATALOG.exercises.map((entry) => entry.id);
    expect(new Set(ids).size).toBe(ids.length);
    for (const id of ids) expect(ExerciseIdSchema.safeParse(id).success, id).toBe(true);
    expect(EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'GENTLE')).toHaveLength(17);
    expect(EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'STRENGTH')).toHaveLength(9);
  });

  it('gives every category at least 3 exercises, and no gentle category carries a load tag (WEL-2)', () => {
    for (const category of ['RELAXATION', 'BREATHING', 'MEDITATION', 'PELVIC_FLOOR', 'STRETCHING', 'STRENGTH']) {
      const entries = EXERCISE_CATALOG.exercises.filter((entry) => entry.category === category);
      expect(entries.length, category).toBeGreaterThanOrEqual(3);
      for (const entry of entries) {
        expect(entry.modality, entry.id).toBe(category === 'STRENGTH' ? 'STRENGTH' : 'GENTLE');
        if (category !== 'STRENGTH') expect(entry.load_tags, entry.id).toStrictEqual([]);
      }
    }
  });

  it('rejects an entry whose category does not match its modality, or one without a category', () => {
    const [first, ...rest] = raw.exercises;
    expect(() => loadExerciseCatalog(withExercises([{ ...first, category: 'STRENGTH' }, ...rest]))).toThrow();
    const { category: _category, ...bare } = first as Record<string, unknown>;
    expect(() => loadExerciseCatalog(withExercises([bare, ...rest]))).toThrow();
  });

  it('indexes every entry by id', () => {
    for (const entry of EXERCISE_CATALOG.exercises) expect(EXERCISE_CATALOG.byId.get(entry.id)).toBe(entry);
    expect(EXERCISE_CATALOG.byId.get('burpees')).toBeUndefined();
  });

  it('has no loaded gentle exercise (WEL-2)', () => {
    const gentle = EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'GENTLE');
    expect(gentle.filter((entry) => entry.load_tags.length > 0)).toStrictEqual([]);
  });

  it('default sessions use known ids of their own modality', () => {
    for (const [modality, ids] of Object.entries(EXERCISE_CATALOG.default_sessions)) {
      for (const id of ids) {
        const entry = EXERCISE_CATALOG.byId.get(id);
        expect(entry?.modality, id).toBe(modality);
      }
    }
  });

  it.each([
    ['a duplicate id', () => withExercises([raw.exercises[0], raw.exercises[0], ...raw.exercises.slice(1)])],
    ['default_sets above max_sets', () => withExercises([{ ...raw.exercises[0], default_sets: 9 }, ...raw.exercises.slice(1)])],
    ['an unknown key', () => withExercises([{ ...raw.exercises[0], weight_kg: 4 }, ...raw.exercises.slice(1)])],
    [
      'a default session with an id of another modality',
      () => ({ ...raw, default_sessions: { ...raw.default_sessions, GENTLE: ['glute_bridge'] } }),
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
