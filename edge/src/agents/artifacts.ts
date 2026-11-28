import type { ZodType } from 'zod';
import {
  type AgentRequestType,
  SupplementFactSheetSchema,
  WeeklyNutritionPlanSchema,
  WorkoutPrescriptionSchema,
} from '../core/contracts/index.ts';

export type ArtifactKind = 'WEEKLY_NUTRITION_PLAN' | 'WORKOUT_PRESCRIPTION' | 'SUPPLEMENT_FACT_SHEET';

/** Output contract of each artifact; the provider decodes against it and the auditor re-checks it. */
export const ARTIFACT_SCHEMAS: Readonly<Record<ArtifactKind, ZodType>> = {
  WEEKLY_NUTRITION_PLAN: WeeklyNutritionPlanSchema,
  WORKOUT_PRESCRIPTION: WorkoutPrescriptionSchema,
  SUPPLEMENT_FACT_SHEET: SupplementFactSheetSchema,
};

/** The artifact each request type produces. */
export const REQUEST_ARTIFACTS: Readonly<Record<AgentRequestType, ArtifactKind>> = {
  NUTRITION_PLAN: 'WEEKLY_NUTRITION_PLAN',
  NUTRITION_REPLACE: 'WEEKLY_NUTRITION_PLAN',
  WORKOUT_PLAN: 'WORKOUT_PRESCRIPTION',
  SUPPLEMENT_INFO: 'SUPPLEMENT_FACT_SHEET',
};
