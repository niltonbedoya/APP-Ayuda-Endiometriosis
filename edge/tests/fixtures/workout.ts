import type { AgentRequest, CheckIn, WorkoutPlan } from '../../src/core/contracts/index.ts';
import { checkIn } from './contracts.ts';

/** Synthetic check-ins per traffic light (rules-v2 §3); `checkIn` itself is GREEN. */
export const redCheckIn: CheckIn = { ...checkIn, discomfort: 7 };
export const yellowCheckIn: CheckIn = { ...checkIn, discomfort: 5 };

export const greenWorkoutRequest: AgentRequest = { type: 'WORKOUT_PLAN', checkin: checkIn };
export const redWorkoutRequest: AgentRequest = { type: 'WORKOUT_PLAN', checkin: redCheckIn, current_phase: 'MENSTRUAL' };

/** Trainer model answers (`TrainerPicksSchema`): ids and sets only. */
export const gentlePicks = {
  exercises: [
    { exercise_id: 'diaphragmatic_breathing', sets: 3 },
    { exercise_id: 'childs_pose', sets: 2 },
    { exercise_id: 'supine_knee_rock', sets: 2 },
  ],
};

/** Valid on GREEN and YELLOW. */
export const strengthPicks = {
  exercises: [
    { exercise_id: 'glute_bridge', sets: 3 },
    { exercise_id: 'forearm_plank', sets: 2 },
    { exercise_id: 'band_row', sets: 4 },
  ],
};

/** A catalog-consistent STRENGTH plan, approved on GREEN and YELLOW. */
export const strengthPlan: WorkoutPlan = {
  modality: 'STRENGTH',
  exercises: [
    {
      exercise_id: 'glute_bridge',
      name: 'Puente de glúteo',
      biomechanical_target: 'glutes and posterior chain',
      sets: 3,
      reps_or_duration: '12 reps',
      video_ref: 'catalog/glute_bridge',
      movement_notes: 'Detente si notas más molestia.',
      load_tags: [],
    },
  ],
  intensity_guidelines: [],
};
