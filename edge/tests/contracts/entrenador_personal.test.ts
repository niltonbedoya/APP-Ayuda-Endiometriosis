import { describe, expect, it } from 'vitest';
import { WorkoutPrescriptionSchema } from '../../src/core/contracts/index.ts';
import { issues, workoutPrescription } from '../fixtures/contracts.ts';

const exercise = workoutPrescription.exercises[0]!;

function withExercise(override: Record<string, unknown>): unknown {
  return { ...workoutPrescription, exercises: [{ ...exercise, ...override }] };
}

describe('WorkoutPrescription contract', () => {
  it('accepts a valid prescription', () => {
    expect(issues(WorkoutPrescriptionSchema, workoutPrescription)).toEqual([]);
  });

  it('accepts an exercise without sets', () => {
    const { sets: _omitted, ...withoutSets } = exercise;
    expect(issues(WorkoutPrescriptionSchema, { ...workoutPrescription, exercises: [withoutSets] })).toEqual([]);
  });

  it.each(['ab', 'glute_bridge', `a${'b'.repeat(63)}`])('accepts the exercise id %s', (exercise_id) => {
    expect(issues(WorkoutPrescriptionSchema, withExercise({ exercise_id }))).toEqual([]);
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
    expect(issues(WorkoutPrescriptionSchema, withExercise(override))).toEqual([expected]);
  });

  it('rejects an unknown modality', () => {
    expect(issues(WorkoutPrescriptionSchema, { ...workoutPrescription, modality: 'CARDIO' })).toEqual([
      'modality:invalid_value',
    ]);
  });
});
