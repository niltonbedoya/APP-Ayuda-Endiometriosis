import { describe, expect, it } from 'vitest';
import { WorkoutPlanSchema } from '../../src/core/contracts/index.ts';
import { issues, workoutPlan } from '../fixtures/contracts.ts';

const exercise = workoutPlan.exercises[0]!;

function withExercise(override: Record<string, unknown>): unknown {
  return { ...workoutPlan, exercises: [{ ...exercise, ...override }] };
}

describe('WorkoutPlan contract', () => {
  it('accepts a valid plan', () => {
    expect(issues(WorkoutPlanSchema, workoutPlan)).toEqual([]);
  });

  it('accepts an exercise without sets', () => {
    const { sets: _omitted, ...withoutSets } = exercise;
    expect(issues(WorkoutPlanSchema, { ...workoutPlan, exercises: [withoutSets] })).toEqual([]);
  });

  it.each(['ab', 'glute_bridge', `a${'b'.repeat(63)}`])('accepts the exercise id %s', (exercise_id) => {
    expect(issues(WorkoutPlanSchema, withExercise({ exercise_id }))).toEqual([]);
  });

  it.each([
    ['unknown load tag', { load_tags: ['EXPLOSIVE'] }, 'exercises.0.load_tags.0:invalid_value'],
    ['missing load tags', { load_tags: undefined }, 'exercises.0.load_tags:invalid_type'],
    ['zero sets', { sets: 0 }, 'exercises.0.sets:too_small'],
    ['unknown exercise key', { weight_kg: 40 }, 'exercises.0:unrecognized_keys'],
    ['a missing exercise id', { exercise_id: undefined }, 'exercises.0.exercise_id:invalid_type'],
    ['an exercise id with capitals or dashes', { exercise_id: 'Glute-Bridge' }, 'exercises.0.exercise_id:invalid_format'],
    ['an exercise id starting with a digit', { exercise_id: '1_bridge' }, 'exercises.0.exercise_id:invalid_format'],
    ['a one-character exercise id', { exercise_id: 'a' }, 'exercises.0.exercise_id:invalid_format'],
    ['an exercise id over 64 characters', { exercise_id: `a${'b'.repeat(64)}` }, 'exercises.0.exercise_id:invalid_format'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(WorkoutPlanSchema, withExercise(override))).toEqual([expected]);
  });

  it('rejects an unknown modality', () => {
    expect(issues(WorkoutPlanSchema, { ...workoutPlan, modality: 'CARDIO' })).toEqual([
      'modality:invalid_value',
    ]);
  });
});
