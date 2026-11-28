import { describe, expect, it } from 'vitest';
import { createSpecialistRegistry, PRODUCTION_SPECIALISTS, runAgentPipeline } from '../../src/agents/index.ts';
import {
  type AgentRequest,
  AgentResponseSchema,
  type LoadTag,
  LoadTagSchema,
  ModalitySchema,
  WorkoutPrescriptionSchema,
} from '../../src/core/contracts/index.ts';
import { catalogGate, modalityFor, workoutViolations } from '../../src/core/safety/index.ts';
import { EXERCISE_CATALOG } from '../../src/core/workout/index.ts';
import { ProviderError } from '../../src/providers/index.ts';
import { fakeProvider } from '../fixtures/agents.ts';
import { catalogGateCases, modalityCases, workoutViolationCases } from '../fixtures/vectors.ts';

/** Every non-empty subset of load tags. */
function loadTagSubsets(): LoadTag[][] {
  const tags = LoadTagSchema.options;
  return Array.from({ length: 2 ** tags.length - 1 }, (_, index) =>
    tags.filter((_tag, bit) => ((index + 1) & (1 << bit)) !== 0),
  );
}

describe('SAF-3 workout gate golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(modalityCases.length).toBeGreaterThan(0);
    expect(workoutViolationCases.length).toBeGreaterThan(0);
  });

  it.each(modalityCases)('modality for $status is $expected', ({ status, expected }) => {
    expect(modalityFor(status)).toBe(expected);
  });

  it.each(workoutViolationCases)('$name', ({ status, prescription, expected }) => {
    expect(workoutViolations(prescription, status)).toStrictEqual(expected);
  });
});

describe('P6-S3 catalog gate golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(catalogGateCases.length).toBeGreaterThan(0);
  });

  it.each(catalogGateCases)('$name', ({ status, pregnant, prescription, expected_violations, expected_normalized }) => {
    const gated = catalogGate(prescription, status, pregnant, EXERCISE_CATALOG);
    expect(gated.violations).toStrictEqual(expected_violations);
    expect(
      gated.exercises.map(({ exercise_id, load_tags, video_ref }) => ({ exercise_id, load_tags, video_ref })),
    ).toStrictEqual(expected_normalized);
  });

  it('keeps every other field of each exercise, in order', () => {
    const exercise = { exercise_id: 'glute_bridge', name: 'Puente', sets: 2, load_tags: ['IMPACT' as const], video_ref: 'x' };
    const gated = catalogGate({ modality: 'STRENGTH', exercises: [exercise] }, 'GREEN', false, EXERCISE_CATALOG);
    expect(gated.exercises).toStrictEqual([{ ...exercise, load_tags: [], video_ref: 'catalog/glute_bridge' }]);
    expect(exercise.load_tags).toStrictEqual(['IMPACT']);
  });

  it('accepts sets equal to the catalog maximum and exercises without sets', () => {
    const exercises = [
      { exercise_id: 'band_row', name: 'Remo', sets: 4, load_tags: [], video_ref: '' },
      { exercise_id: 'bird_dog', name: 'Bird dog', load_tags: [], video_ref: '' },
    ];
    expect(catalogGate({ modality: 'STRENGTH', exercises }, 'YELLOW', false, EXERCISE_CATALOG).violations).toStrictEqual([]);
  });

  it('skips every other check for an unknown id, repeated or not', () => {
    const unknown = { exercise_id: 'burpees', name: 'Burpees', sets: 99, load_tags: [], video_ref: '' };
    const gated = catalogGate({ modality: 'STRENGTH', exercises: [unknown, unknown] }, 'GREEN', true, EXERCISE_CATALOG);
    expect(gated.violations).toStrictEqual(['UNKNOWN_EXERCISE:burpees']);
  });
});

describe('SAF-3 no RED prescription with loaded exercises passes', () => {
  it.each(ModalitySchema.options)('%s plans with any load tag are rejected on RED', (modality) => {
    for (const load_tags of loadTagSubsets()) {
      const violations = workoutViolations({ modality, exercises: [{ name: 'Ejercicio', load_tags }] }, 'RED');
      expect(violations, load_tags.join(',')).toContain('FORBIDDEN_LOAD_ON_RED:Ejercicio');
    }
  });

  it('a strength plan is rejected on RED even without loaded exercises', () => {
    expect(workoutViolations({ modality: 'STRENGTH', exercises: [] }, 'RED')).toStrictEqual(['STRENGTH_ON_RED']);
  });

  it('sorts codes by Unicode code point, not UTF-16 code unit', () => {
    // U+FF5E sorts before U+1F600 by code point; UTF-16 default sort would put the emoji first.
    const exercises = [
      { name: '\u{1F600}', load_tags: ['IMPACT' as const] },
      { name: '～', load_tags: ['IMPACT' as const] },
    ];
    expect(workoutViolations({ modality: 'RESTORATIVE', exercises }, 'RED')).toStrictEqual([
      'FORBIDDEN_LOAD_ON_RED:～',
      'FORBIDDEN_LOAD_ON_RED:\u{1F600}',
    ]);
  });

  it('YELLOW and GREEN never report violations', () => {
    const exercises = [{ name: 'Sentadilla', load_tags: LoadTagSchema.options }];
    for (const status of ['YELLOW', 'GREEN'] as const) {
      expect(workoutViolations({ modality: 'STRENGTH', exercises }, status)).toStrictEqual([]);
      expect(workoutViolations({ modality: 'RESTORATIVE', exercises }, status)).toStrictEqual([]);
    }
  });

  it('reports each loaded exercise once', () => {
    const exercise = { name: 'Burpees', load_tags: ['IMPACT' as const] };
    const violations = workoutViolations({ modality: 'RESTORATIVE', exercises: [exercise, exercise] }, 'RED');
    expect(violations).toStrictEqual(['FORBIDDEN_LOAD_ON_RED:Burpees']);
  });
});

describe('P6-S6 exit: RED never yields strength or hyperpressure exercises', () => {
  const registry = createSpecialistRegistry(PRODUCTION_SPECIALISTS);
  const allIds = EXERCISE_CATALOG.exercises.map((entry) => entry.id);
  const strengthIds = EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'STRENGTH').map((entry) => entry.id);
  const pick = (id: string) => ({ exercise_id: id, sets: 1 });

  /** Every model answer worth trying on RED: each catalog id next to two others, all-strength, unknown ids, junk. */
  const answers: unknown[] = [
    ...allIds.map((id, index) => ({
      exercises: [pick(id), pick(allIds[(index + 1) % allIds.length]!), pick(allIds[(index + 2) % allIds.length]!)],
    })),
    { exercises: strengthIds.slice(0, 6).map(pick) },
    { exercises: [pick('heavy_squat'), pick('burpees'), pick('crunches')] },
    { exercises: strengthIds.slice(0, 3).map((id) => ({ exercise_id: id, sets: 99 })) },
    { modality: 'STRENGTH', exercises: [] },
    new ProviderError('gemini', 'server_error', 503),
  ];

  it.each([false, true])('pregnant %s: every emitted RED prescription is restorative and unloaded', async (pregnant) => {
    for (const answer of answers) {
      const request: AgentRequest = {
        type: 'WORKOUT_PLAN',
        checkin: { pain_score: 7, pain_onset: 'GRADUAL', energy: 3, bloating: 1, bleeding_level: 'LIGHT', symptoms: [] },
        profile: { pregnant, breastfeeding: false, anticoagulants: false },
      };
      const outcome = await runAgentPipeline(request, { registry, provider: () => fakeProvider(answer, answer) });
      if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
      const response = AgentResponseSchema.parse(outcome.response);
      const label = JSON.stringify(answer);
      expect(response.result, label).toBeDefined();
      const result = WorkoutPrescriptionSchema.parse(response.result);
      expect(result.modality, label).toBe('RESTORATIVE');
      expect(result.exercises.length, label).toBeGreaterThan(0);
      for (const exercise of result.exercises) {
        const entry = EXERCISE_CATALOG.byId.get(exercise.exercise_id);
        expect(entry?.modality, label).toBe('RESTORATIVE');
        expect(entry?.load_tags, label).toStrictEqual([]);
        expect(exercise.load_tags, label).toStrictEqual([]);
      }
    }
  });
});
