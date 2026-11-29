import type { ZodType } from 'zod';
import {
  type AgentRequestType,
  WeeklyNutritionPlanSchema,
  WorkoutPlanSchema,
} from '../core/contracts/index.ts';

export type ArtifactKind = 'WEEKLY_NUTRITION_PLAN' | 'WORKOUT_PLAN';

/** Output contract of each artifact; the provider decodes against it and the auditor re-checks it. */
export const ARTIFACT_SCHEMAS: Readonly<Record<ArtifactKind, ZodType>> = {
  WEEKLY_NUTRITION_PLAN: WeeklyNutritionPlanSchema,
  WORKOUT_PLAN: WorkoutPlanSchema,
};

/** The artifact each request type produces. */
export const REQUEST_ARTIFACTS: Readonly<Record<AgentRequestType, ArtifactKind>> = {
  NUTRITION_PLAN: 'WEEKLY_NUTRITION_PLAN',
  NUTRITION_REPLACE: 'WEEKLY_NUTRITION_PLAN',
  WORKOUT_PLAN: 'WORKOUT_PLAN',
};
