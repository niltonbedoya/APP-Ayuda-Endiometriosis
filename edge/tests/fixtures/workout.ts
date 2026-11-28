import type { AgentRequest, CheckIn, RiskProfile, WorkoutPrescription } from '../../src/core/contracts/index.ts';
import { checkIn } from './contracts.ts';

/** Synthetic check-ins per traffic light (rules-v1 §3); `checkIn` itself is GREEN. */
export const redCheckIn: CheckIn = { ...checkIn, pain_score: 7 };
export const yellowCheckIn: CheckIn = { ...checkIn, pain_score: 5 };

export const pregnantProfile: RiskProfile = { pregnant: true, breastfeeding: false, anticoagulants: false };

export const greenWorkoutRequest: AgentRequest = { type: 'WORKOUT_PLAN', checkin: checkIn };
export const redWorkoutRequest: AgentRequest = { type: 'WORKOUT_PLAN', checkin: redCheckIn, current_phase: 'MENSTRUAL' };

/** Trainer model answers (`TrainerPicksSchema`): ids and sets only. */
export const restorativePicks = {
  exercises: [
    { exercise_id: 'diaphragmatic_breathing', sets: 3 },
    { exercise_id: 'childs_pose', sets: 2 },
    { exercise_id: 'supine_knee_rock', sets: 2 },
  ],
};

/** Valid on GREEN/YELLOW without pregnancy; `forearm_plank` is excluded in pregnancy. */
export const strengthPicks = {
  exercises: [
    { exercise_id: 'glute_bridge', sets: 3 },
    { exercise_id: 'forearm_plank', sets: 2 },
    { exercise_id: 'band_row', sets: 4 },
  ],
};

/** A catalog-consistent STRENGTH prescription, approved on GREEN and YELLOW without pregnancy. */
export const strengthPrescription: WorkoutPrescription = {
  modality: 'STRENGTH',
  exercises: [
    {
      exercise_id: 'glute_bridge',
      name: 'Puente de glúteo',
      biomechanical_target: 'glutes and posterior chain',
      sets: 3,
      reps_or_duration: '12 reps',
      video_ref: 'catalog/glute_bridge',
      safety_notes: 'Detente si aumenta el dolor.',
      load_tags: [],
    },
  ],
  contraindicated_movements: [],
};
