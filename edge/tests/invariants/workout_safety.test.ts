import { describe, expect, it } from 'vitest';
import { auditArtifact, createSpecialistRegistry, PRODUCTION_SPECIALISTS, runAgentPipeline } from '../../src/agents/index.ts';
import {
  type AgentRequest,
  AgentResponseSchema,
  type LoadTag,
  LoadTagSchema,
  ModalitySchema,
  WorkoutPlanSchema,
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

describe('WEL-2 workout gate golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(modalityCases.length).toBeGreaterThan(0);
    expect(workoutViolationCases.length).toBeGreaterThan(0);
  });

  it.each(modalityCases)('modality for $status is $expected', ({ status, expected }) => {
    expect(modalityFor(status)).toBe(expected);
  });

  it.each(workoutViolationCases)('$name', ({ status, plan, expected }) => {
    expect(workoutViolations(plan, status)).toStrictEqual(expected);
  });
});

describe('P6-S3 catalog gate golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(catalogGateCases.length).toBeGreaterThan(0);
  });

  it.each(catalogGateCases)('$name', ({ status, plan, expected_violations, expected_normalized }) => {
    const gated = catalogGate(plan, status, EXERCISE_CATALOG);
    expect(gated.violations).toStrictEqual(expected_violations);
    expect(
      gated.exercises.map(({ exercise_id, load_tags, video_ref }) => ({ exercise_id, load_tags, video_ref })),
    ).toStrictEqual(expected_normalized);
  });

  it('keeps every other field of each exercise, in order', () => {
    const exercise = { exercise_id: 'glute_bridge', name: 'Puente', sets: 2, load_tags: ['IMPACT' as const], video_ref: 'x' };
    const gated = catalogGate({ modality: 'STRENGTH', exercises: [exercise] }, 'GREEN', EXERCISE_CATALOG);
    expect(gated.exercises).toStrictEqual([{ ...exercise, load_tags: [], video_ref: 'catalog/glute_bridge' }]);
    expect(exercise.load_tags).toStrictEqual(['IMPACT']);
  });

  it('accepts sets equal to the catalog maximum and exercises without sets', () => {
    const exercises = [
      { exercise_id: 'band_row', name: 'Remo', sets: 4, load_tags: [], video_ref: '' },
      { exercise_id: 'bird_dog', name: 'Bird dog', load_tags: [], video_ref: '' },
    ];
    expect(catalogGate({ modality: 'STRENGTH', exercises }, 'YELLOW', EXERCISE_CATALOG).violations).toStrictEqual([]);
  });

  it('skips every other check for an unknown id, repeated or not', () => {
    const unknown = { exercise_id: 'burpees', name: 'Burpees', sets: 99, load_tags: [], video_ref: '' };
    const gated = catalogGate({ modality: 'STRENGTH', exercises: [unknown, unknown] }, 'GREEN', EXERCISE_CATALOG);
    expect(gated.violations).toStrictEqual(['UNKNOWN_EXERCISE:burpees']);
  });
});

describe('WEL-2 no RED plan with loaded exercises passes', () => {
  it.each(ModalitySchema.options)('%s plans with any load tag are rejected on RED', (modality) => {
    for (const load_tags of loadTagSubsets()) {
      const violations = workoutViolations({ modality, exercises: [{ name: 'Ejercicio', load_tags }] }, 'RED');
      expect(violations, load_tags.join(',')).toContain('FORBIDDEN_LOAD_ON_RED:Ejercicio');
    }
  });

  it('a strength plan is rejected on RED even without loaded exercises', () => {
    expect(workoutViolations({ modality: 'STRENGTH', exercises: [] }, 'RED')).toStrictEqual(['STRENGTH_ON_RED']);
  });

  it('every gentle category of the catalog passes the gate on RED, and every strength entry is rejected there', () => {
    const gentle = EXERCISE_CATALOG.exercises.filter((entry) => entry.category !== 'STRENGTH');
    const accepted = catalogGate(
      { modality: 'GENTLE', exercises: gentle.map((entry) => ({ exercise_id: entry.id, name: entry.id, load_tags: [], video_ref: entry.video_ref })) },
      'RED',
      EXERCISE_CATALOG,
    );
    expect(accepted.violations).toStrictEqual([]);
    const strength = EXERCISE_CATALOG.exercises.filter((entry) => entry.category === 'STRENGTH');
    const rejected = catalogGate(
      { modality: 'STRENGTH', exercises: strength.map((entry) => ({ exercise_id: entry.id, name: entry.id, load_tags: entry.load_tags, video_ref: entry.video_ref })) },
      'RED',
      EXERCISE_CATALOG,
    );
    expect(rejected.violations).toContain('STRENGTH_ON_RED');
  });

  it('sorts codes by Unicode code point, not UTF-16 code unit', () => {
    // U+FF5E sorts before U+1F600 by code point; UTF-16 default sort would put the emoji first.
    const exercises = [
      { name: '\u{1F600}', load_tags: ['IMPACT' as const] },
      { name: '～', load_tags: ['IMPACT' as const] },
    ];
    expect(workoutViolations({ modality: 'GENTLE', exercises }, 'RED')).toStrictEqual([
      'FORBIDDEN_LOAD_ON_RED:～',
      'FORBIDDEN_LOAD_ON_RED:\u{1F600}',
    ]);
  });

  it('YELLOW and GREEN never report violations', () => {
    const exercises = [{ name: 'Sentadilla', load_tags: LoadTagSchema.options }];
    for (const status of ['YELLOW', 'GREEN'] as const) {
      expect(workoutViolations({ modality: 'STRENGTH', exercises }, status)).toStrictEqual([]);
      expect(workoutViolations({ modality: 'GENTLE', exercises }, status)).toStrictEqual([]);
    }
  });

  it('reports each loaded exercise once', () => {
    const exercise = { name: 'Burpees', load_tags: ['IMPACT' as const] };
    const violations = workoutViolations({ modality: 'GENTLE', exercises: [exercise, exercise] }, 'RED');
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

  it('every emitted RED plan is gentle and unloaded', async () => {
    for (const answer of answers) {
      const request: AgentRequest = {
        type: 'WORKOUT_PLAN',
        checkin: { discomfort: 7, energy: 3, bloating: 1, flow_level: 'LIGHT' },
      };
      const outcome = await runAgentPipeline(request, { registry, provider: () => fakeProvider(answer, answer) });
      if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
      const response = AgentResponseSchema.parse(outcome.response);
      const label = JSON.stringify(answer);
      expect(response.result, label).toBeDefined();
      const result = WorkoutPlanSchema.parse(response.result);
      expect(result.modality, label).toBe('GENTLE');
      expect(result.exercises.length, label).toBeGreaterThan(0);
      for (const exercise of result.exercises) {
        const entry = EXERCISE_CATALOG.byId.get(exercise.exercise_id);
        expect(entry?.modality, label).toBe('GENTLE');
        expect(entry?.load_tags, label).toStrictEqual([]);
        expect(exercise.load_tags, label).toStrictEqual([]);
      }
    }
  });
});

describe('WEL-2: on RED, only gentle work', () => {
  const red = { traffic_light_status: 'RED' } as const;
  const gentle = EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'GENTLE');
  const gentlePlan = {
    modality: 'GENTLE' as const,
    exercises: gentle.slice(0, 3).map((entry) => ({
      exercise_id: entry.id,
      name: entry.id,
      biomechanical_target: 'movilidad',
      sets: 1,
      reps_or_duration: '60 s',
      video_ref: entry.video_ref,
      movement_notes: 'Despacio.',
      load_tags: [],
    })),
    intensity_guidelines: ['Ritmo suave.'],
  };

  it('RED selects GENTLE, and every GENTLE catalog exercise is unloaded', () => {
    expect(modalityFor('RED')).toBe('GENTLE');
    expect(gentle.length).toBeGreaterThan(0);
    for (const entry of gentle) expect(entry.load_tags, entry.id).toStrictEqual([]);
  });

  it('a GENTLE plan on RED passes the gate and the auditor', () => {
    expect(workoutViolations(gentlePlan, 'RED')).toStrictEqual([]);
    expect(catalogGate(gentlePlan, 'RED', EXERCISE_CATALOG).violations).toStrictEqual([]);
    const report = auditArtifact('WORKOUT_PLAN', gentlePlan, red);
    expect(report.status).toBe('APPROVED');
    expect(report.safety_violations).toStrictEqual([]);
    expect(WorkoutPlanSchema.parse(report.payload)).toStrictEqual(gentlePlan);
  });

  it.each(LoadTagSchema.options)('any load tag on RED fails at the gate: %s', (tag) => {
    for (const modality of ModalitySchema.options) {
      const plan = { modality, exercises: [{ name: 'Ejercicio', load_tags: [tag] }] };
      expect(workoutViolations(plan, 'RED'), modality).toContain('FORBIDDEN_LOAD_ON_RED:Ejercicio');
    }
  });

  // The auditor overwrites model load tags from the catalog, so the loaded exercises are the catalog's own.
  const loaded = EXERCISE_CATALOG.exercises.filter((entry) => entry.load_tags.length > 0);

  it('the catalog has loaded exercises to try', () => {
    expect(loaded.length).toBeGreaterThan(0);
  });

  it.each(loaded.map((entry) => [entry.id, entry.load_tags.join(',')]))(
    'any load tag on RED fails at the auditor: %s (%s) in a GENTLE plan',
    (id) => {
      const plan = {
        ...gentlePlan,
        exercises: [{ ...gentlePlan.exercises[0]!, exercise_id: id!, name: 'Cargado', load_tags: [] }],
      };
      const report = auditArtifact('WORKOUT_PLAN', plan, red);
      expect(report.status).toBe('REJECTED_WITH_RETRY');
      expect(report.safety_violations).toContain('FORBIDDEN_LOAD_ON_RED:Cargado');
      expect(report.payload).toBeNull();
    },
  );
});
