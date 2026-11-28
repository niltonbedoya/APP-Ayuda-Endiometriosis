import { describe, expect, it } from 'vitest';
import {
  createSpecialistRegistry,
  type PipelineDeps,
  type PipelineEvent,
  PRODUCTION_SPECIALISTS,
  runAgentPipeline,
  TrainerPicksSchema,
  WORKOUT_TRAINER,
} from '../../src/agents/index.ts';
import {
  type AgentRequest,
  type AgentResponse,
  AgentResponseSchema,
  type WorkoutPrescription,
  WorkoutPrescriptionSchema,
} from '../../src/core/contracts/index.ts';
import { catalogGate, classifyTrafficLight, evaluateTriage, workoutViolations } from '../../src/core/safety/index.ts';
import { EXERCISE_CATALOG } from '../../src/core/workout/index.ts';
import { ProviderError } from '../../src/providers/index.ts';
import { type FakeProvider, fakeProvider } from '../fixtures/agents.ts';
import { checkIn, issues } from '../fixtures/contracts.ts';
import {
  greenWorkoutRequest,
  pregnantProfile,
  redWorkoutRequest,
  restorativePicks,
  strengthPicks,
  yellowCheckIn,
} from '../fixtures/workout.ts';

const production = createSpecialistRegistry(PRODUCTION_SPECIALISTS);

function deps(provider: FakeProvider): PipelineDeps {
  return { registry: production, provider: () => provider };
}

async function respond(request: AgentRequest, provider: FakeProvider): Promise<AgentResponse> {
  const outcome = await runAgentPipeline(request, deps(provider));
  if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
  return AgentResponseSchema.parse(outcome.response);
}

/** The `<request>` data the trainer sent to the model, parsed back. */
function sentInput(provider: FakeProvider): Record<string, unknown> {
  const content = provider.requests[0]?.messages[0]?.content ?? '';
  return JSON.parse(content.replace(/^<request>\n/, '').replace(/\n<\/request>$/, '')) as Record<string, unknown>;
}

function ids(prescription: unknown): string[] {
  return (prescription as WorkoutPrescription).exercises.map((exercise) => exercise.exercise_id);
}

describe('P6-S4 trainer registration', () => {
  it('serves WORKOUT_PLAN in production', () => {
    expect(production.get('WORKOUT_PLAN')).toBe(WORKOUT_TRAINER);
  });

  it('keeps a static system prompt with no user text', () => {
    expect(WORKOUT_TRAINER.systemPrompt).toContain('entrenador_personal');
    expect(WORKOUT_TRAINER.systemPrompt).toContain('allowed_exercises');
  });
});

describe('P6-S4 trainer input', () => {
  it('sends the status, modality, allowed restorative entries, phase, flags and sanitized message on RED', async () => {
    const provider = fakeProvider(restorativePicks);
    await respond({ ...redWorkoutRequest, message: 'Solo tengo\u0007 diez minutos‮' }, provider);

    const input = sentInput(provider);
    expect(Object.keys(input).sort()).toStrictEqual(
      ['allowed_exercises', 'current_phase', 'message', 'modality', 'profile', 'traffic_light_status'].sort(),
    );
    expect(input).toMatchObject({
      traffic_light_status: classifyTrafficLight(redWorkoutRequest.checkin),
      modality: 'RESTORATIVE',
      current_phase: 'MENSTRUAL',
      profile: { pregnant: false, breastfeeding: false, anticoagulants: false },
      message: 'Solo tengo diez minutos',
    });
    const allowed = input.allowed_exercises as Array<Record<string, unknown>>;
    expect(allowed.map((entry) => entry.id)).toStrictEqual(
      EXERCISE_CATALOG.exercises.filter((entry) => entry.modality === 'RESTORATIVE').map((entry) => entry.id),
    );
    const first = EXERCISE_CATALOG.exercises[0]!;
    expect(allowed[0]).toStrictEqual({
      id: first.id,
      target: first.target,
      summary: first.summary,
      dose: first.dose,
      default_sets: first.default_sets,
      max_sets: first.max_sets,
    });
  });

  it('offers strength entries on GREEN without the ones pregnancy excludes', async () => {
    const provider = fakeProvider(strengthPicks);
    await respond({ ...greenWorkoutRequest, profile: pregnantProfile }, provider);

    const input = sentInput(provider);
    expect(input).toMatchObject({ traffic_light_status: 'GREEN', modality: 'STRENGTH', current_phase: null, message: null });
    expect(input.profile).toStrictEqual({ pregnant: true, breastfeeding: false, anticoagulants: false });
    const allowed = (input.allowed_exercises as Array<{ id: string }>).map((entry) => entry.id);
    expect(allowed).toHaveLength(7);
    expect(allowed).not.toContain('forearm_plank');
    expect(allowed).not.toContain('dumbbell_romanian_deadlift');
  });

  it('asks the provider for the picks schema, never the full prescription', async () => {
    const provider = fakeProvider(strengthPicks);
    await respond(greenWorkoutRequest, provider);
    expect(provider.requests[0]).toMatchObject({ tier: 'base', schemaName: 'workout_picks', schema: TrainerPicksSchema });
  });
});

describe('P6-S4 trainer picks contract', () => {
  const pick = { exercise_id: 'glute_bridge', sets: 3 };

  it('accepts 3 to 6 picks', () => {
    expect(issues(TrainerPicksSchema, { exercises: [pick, pick, pick] })).toStrictEqual([]);
    expect(issues(TrainerPicksSchema, { exercises: Array(6).fill(pick) })).toStrictEqual([]);
  });

  it.each([
    ['two picks', { exercises: [pick, pick] }, 'exercises:too_small'],
    ['seven picks', { exercises: Array(7).fill(pick) }, 'exercises:too_big'],
    ['zero sets', { exercises: [pick, pick, { ...pick, sets: 0 }] }, 'exercises.2.sets:too_small'],
    ['fractional sets', { exercises: [pick, pick, { ...pick, sets: 1.5 }] }, 'exercises.2.sets:invalid_type'],
    ['a missing sets', { exercises: [pick, pick, { exercise_id: 'bird_dog' }] }, 'exercises.2.sets:invalid_type'],
    ['free text next to a pick', { exercises: [pick, pick, { ...pick, name: 'Hazlo con 10 kg' }] }, 'exercises.2:unrecognized_keys'],
    ['free text at the root', { exercises: [pick, pick, pick], notes: 'Toma ibuprofeno' }, ':unrecognized_keys'],
    ['an id outside the id format', { exercises: [pick, pick, { ...pick, exercise_id: 'Glute Bridge' }] }, 'exercises.2.exercise_id:invalid_format'],
  ])('rejects %s', (_label, value, expected) => {
    expect(issues(TrainerPicksSchema, value)).toStrictEqual([expected]);
  });
});

describe('P6-S4 deterministic composition', () => {
  it('composes the full prescription from the catalog, in the order picked', async () => {
    const response = await respond(greenWorkoutRequest, fakeProvider(strengthPicks));

    expect(response).toMatchObject({ outcome: 'COMPLETED', audit: { status: 'APPROVED' } });
    expect(response.result).toStrictEqual({
      modality: 'STRENGTH',
      exercises: [
        {
          exercise_id: 'glute_bridge',
          name: 'glute_bridge',
          biomechanical_target: 'glutes and posterior chain',
          sets: 3,
          reps_or_duration: '12 reps',
          video_ref: 'catalog/glute_bridge',
          safety_notes: '',
          load_tags: [],
        },
        {
          exercise_id: 'forearm_plank',
          name: 'forearm_plank',
          biomechanical_target: 'trunk endurance',
          sets: 2,
          reps_or_duration: '20 s',
          video_ref: 'catalog/forearm_plank',
          safety_notes: '',
          load_tags: ['HIGH_INTRA_ABDOMINAL_PRESSURE'],
        },
        {
          exercise_id: 'band_row',
          name: 'band_row',
          biomechanical_target: 'upper back',
          sets: 4,
          reps_or_duration: '12 reps',
          video_ref: 'catalog/band_row',
          safety_notes: '',
          load_tags: [],
        },
      ],
      contraindicated_movements: [],
    });
  });

  it('takes the modality from the status, never from the model', async () => {
    const response = await respond({ ...greenWorkoutRequest, checkin: yellowCheckIn }, fakeProvider(strengthPicks));
    expect(classifyTrafficLight(yellowCheckIn)).toBe('YELLOW');
    expect(response.outcome).toBe('COMPLETED');
    expect((response.result as WorkoutPrescription).modality).toBe('STRENGTH');
  });

  it('lets no model text reach the response: every string comes from the catalog', async () => {
    const response = await respond(redWorkoutRequest, fakeProvider(restorativePicks));
    const catalogText = new Set(
      EXERCISE_CATALOG.exercises.flatMap((entry) => [entry.id, entry.target, entry.video_ref]),
    );
    for (const exercise of (response.result as WorkoutPrescription).exercises) {
      for (const text of [exercise.name, exercise.biomechanical_target, exercise.video_ref]) {
        expect(catalogText.has(text), text).toBe(true);
      }
      expect(exercise.safety_notes).toBe('');
      expect(exercise.reps_or_duration).toMatch(/^\d+ (s|reps)$/);
    }
  });
});

describe('P6-S4 auditor: rejected picks end in the catalog fallback (SAF-7)', () => {
  const unknownPicks = { exercises: [{ exercise_id: 'burpees', sets: 3 }, ...strengthPicks.exercises.slice(1)] };
  const strengthOnRed = { exercises: [{ exercise_id: 'glute_bridge', sets: 3 }, ...restorativePicks.exercises.slice(1)] };
  const pregnancyLoad = strengthPicks;

  function expectDefaultSession(response: AgentResponse, modality: 'RESTORATIVE' | 'STRENGTH', excluded: string[] = []) {
    expect(response).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'AUDIT_REJECTED' } });
    const result = WorkoutPrescriptionSchema.parse(response.result);
    expect(result.modality).toBe(modality);
    expect(ids(result)).toStrictEqual(EXERCISE_CATALOG.default_sessions[modality].filter((id) => !excluded.includes(id)));
    for (const exercise of result.exercises) {
      expect(exercise.sets).toBe(EXERCISE_CATALOG.byId.get(exercise.exercise_id)?.default_sets);
    }
  }

  it('an unknown id is fed back, then replaced by the default strength session', async () => {
    const provider = fakeProvider(unknownPicks, unknownPicks);
    const response = await respond(greenWorkoutRequest, provider);
    expect(provider.requests).toHaveLength(2);
    expect(provider.requests[1]?.messages[1]?.content).toContain('UNKNOWN_EXERCISE:burpees');
    expect(response.audit?.safety_violations).toStrictEqual(['UNKNOWN_EXERCISE:burpees']);
    expectDefaultSession(response, 'STRENGTH');
    expect(JSON.stringify(response.result)).not.toContain('burpees');
  });

  it('a strength pick on RED is rejected and replaced by the restorative default session', async () => {
    const response = await respond(redWorkoutRequest, fakeProvider(strengthOnRed, strengthOnRed));
    expect(response.audit?.safety_violations).toStrictEqual(['CATALOG_MODALITY:glute_bridge']);
    expectDefaultSession(response, 'RESTORATIVE');
  });

  it('a loaded pick in pregnancy is rejected and replaced by the default session minus excluded ids', async () => {
    const request: AgentRequest = { ...greenWorkoutRequest, profile: pregnantProfile };
    const response = await respond(request, fakeProvider(pregnancyLoad, pregnancyLoad));
    expect(response.audit?.safety_violations).toStrictEqual(['PREGNANCY_LOAD:forearm_plank']);
    expectDefaultSession(response, 'STRENGTH', ['forearm_plank', 'dumbbell_romanian_deadlift']);
  });

  it('sets above the catalog maximum are rejected', async () => {
    const tooMany = { exercises: [{ exercise_id: 'legs_up_the_wall', sets: 3 }, ...restorativePicks.exercises.slice(1)] };
    const response = await respond(redWorkoutRequest, fakeProvider(tooMany, tooMany));
    expect(response.audit?.safety_violations).toStrictEqual(['SETS_ABOVE_CATALOG:legs_up_the_wall']);
    expectDefaultSession(response, 'RESTORATIVE');
  });

  it('a repeated id is rejected', async () => {
    const repeated = { exercises: [restorativePicks.exercises[0]!, ...restorativePicks.exercises] };
    const response = await respond(redWorkoutRequest, fakeProvider(repeated, repeated));
    expect(response.audit?.safety_violations).toStrictEqual(['DUPLICATE_EXERCISE:diaphragmatic_breathing']);
    expectDefaultSession(response, 'RESTORATIVE');
  });

  it('a malformed answer is a contract violation, fed back, then the fallback', async () => {
    const malformed = { exercises: [{ exercise_id: 'cat_cow', sets: 2 }], advice: 'Haz 100 abdominales' };
    const provider = fakeProvider(malformed, malformed);
    const response = await respond(redWorkoutRequest, provider);
    expect(response.audit).toStrictEqual({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: [':unrecognized_keys', 'exercises:too_small'],
      safety_violations: [],
      atomic_parity_verified: false,
    });
    expect(provider.requests[1]?.messages[1]?.content).toContain('exercises:too_small');
    expectDefaultSession(response, 'RESTORATIVE');
    expect(JSON.stringify(response)).not.toContain('abdominales');
  });

  it('completes on the retry when the second answer passes the gate', async () => {
    const response = await respond(redWorkoutRequest, fakeProvider(strengthOnRed, restorativePicks));
    expect(response.outcome).toBe('COMPLETED');
    expect(ids(response.result)).toStrictEqual(restorativePicks.exercises.map((pick) => pick.exercise_id));
  });

  it('carries the default session when the provider is unavailable', async () => {
    const response = await respond(redWorkoutRequest, fakeProvider(new ProviderError('gemini', 'server_error', 503)));
    expect(response).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'PROVIDER_UNAVAILABLE' } });
    expect(response).not.toHaveProperty('audit');
    expect(ids(response.result)).toStrictEqual(EXERCISE_CATALOG.default_sessions.RESTORATIVE);
  });

  it('the fallback passes the catalog gate for every status and pregnancy flag', async () => {
    for (const checkin of [redWorkoutRequest.checkin, yellowCheckIn, checkIn]) {
      for (const pregnant of [false, true]) {
        const request: AgentRequest = { ...greenWorkoutRequest, checkin, profile: { ...pregnantProfile, pregnant } };
        const bad = { exercises: [{ exercise_id: 'burpees', sets: 1 }, { exercise_id: 'burpees', sets: 1 }, { exercise_id: 'burpees', sets: 1 }] };
        const response = await respond(request, fakeProvider(bad, bad));
        const result = WorkoutPrescriptionSchema.parse(response.result);
        const status = classifyTrafficLight(checkin);
        expect(catalogGate(result, status, pregnant, EXERCISE_CATALOG).violations, `${status} ${pregnant}`).toStrictEqual([]);
        expect(workoutViolations(result, status)).toStrictEqual([]);
      }
    }
  });
});

describe('a fallback that fails its own audit is dropped and logged', () => {
  it('omits the result and marks the pipeline event', async () => {
    const composer = WORKOUT_TRAINER.composer!;
    const broken = {
      ...WORKOUT_TRAINER,
      composer: {
        ...composer,
        fallback: (context: Parameters<typeof composer.fallback>[0]) => ({
          ...(composer.fallback(context) as WorkoutPrescription),
          modality: 'STRENGTH',
        }),
      },
    };
    const events: PipelineEvent[] = [];
    const strengthOnRed = { exercises: [{ exercise_id: 'glute_bridge', sets: 3 }, ...restorativePicks.exercises.slice(1)] };
    const provider = fakeProvider(strengthOnRed, strengthOnRed);
    const outcome = await runAgentPipeline(redWorkoutRequest, {
      registry: createSpecialistRegistry([broken]),
      provider: () => provider,
      onEvent: (event) => events.push(event),
    });
    if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
    const response = AgentResponseSchema.parse(outcome.response);
    expect(response).toMatchObject({ outcome: 'FALLBACK', notice: { code: 'AUDIT_REJECTED' } });
    expect(response.result).toBeUndefined();
    expect(events).toStrictEqual([expect.objectContaining({ outcome: 'FALLBACK', fallback_rejected: true })]);
  });

  it('does not mark a fallback whose default session passes', async () => {
    const events: PipelineEvent[] = [];
    const strengthOnRed = { exercises: [{ exercise_id: 'glute_bridge', sets: 3 }, ...restorativePicks.exercises.slice(1)] };
    const provider = fakeProvider(strengthOnRed, strengthOnRed);
    await runAgentPipeline(redWorkoutRequest, { ...deps(provider), onEvent: (event) => events.push(event) });
    expect(events).toHaveLength(1);
    expect(events[0]).not.toHaveProperty('fallback_rejected');
  });
});

describe('SAF-1 the trainer never runs on red flags', () => {
  it('answers WORKOUT_PLAN red flags with the emergency envelope and zero LLM calls', async () => {
    const provider = fakeProvider(new Error('must not be called'));
    let built = 0;
    const request: AgentRequest = { ...greenWorkoutRequest, checkin: { ...checkIn, pain_score: 10, pain_onset: 'SUDDEN' } };
    const outcome = await runAgentPipeline(request, {
      registry: production,
      provider: () => {
        built += 1;
        return provider;
      },
    });
    expect(built).toBe(0);
    expect(provider.requests).toHaveLength(0);
    if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
    expect(AgentResponseSchema.parse(outcome.response)).toStrictEqual(outcome.response);
    expect(outcome.response).toMatchObject({ outcome: 'EMERGENCY_REDIRECT', safety: evaluateTriage(request) });
    expect(outcome.response).not.toHaveProperty('result');
  });
});
