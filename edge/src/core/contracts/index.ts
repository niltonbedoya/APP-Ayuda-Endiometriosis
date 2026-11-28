import type { ZodType } from 'zod';
import { AgentRequestSchema } from './agent-request.ts';
import { AgentResponseSchema } from './agent-response.ts';
import { AuditReportSchema } from './audit-report.ts';
import { BiologicalStateSchema } from './biological-state.ts';
import { CheckInSchema } from './check-in.ts';
import { GroceryItemSchema } from './grocery-item.ts';
import { IngredientSchema } from './ingredient.ts';
import { KnowledgeContentSchema } from './knowledge-content.ts';
import { MealSchema, MenuDaySchema } from './menu.ts';
import { RiskProfileSchema } from './risk-profile.ts';
import { SafetyEvaluationSchema } from './safety-evaluation.ts';
import { SupplementFactSheetSchema } from './supplement-fact-sheet.ts';
import { TriageInputSchema } from './triage-input.ts';
import { WeeklyNutritionPlanSchema } from './weekly-nutrition-plan.ts';
import { WorkoutPrescriptionSchema } from './workout-prescription.ts';

export * from './agent-request.ts';
export * from './agent-response.ts';
export * from './audit-report.ts';
export * from './biological-state.ts';
export * from './check-in.ts';
export * from './grocery-item.ts';
export * from './ingredient.ts';
export * from './knowledge-content.ts';
export * from './knowledge-content.ts';
export * from './menu.ts';
export * from './primitives.ts';
export * from './risk-profile.ts';
export * from './safety-evaluation.ts';
export * from './supplement-fact-sheet.ts';
export * from './triage-input.ts';
export * from './user-text.ts';
export * from './weekly-nutrition-plan.ts';
export * from './workout-prescription.ts';

/** Wire contracts shared with the native apps, exported as JSON Schema to `shared/contracts/schemas/`. */
export const CONTRACT_SCHEMAS: Readonly<Record<string, ZodType>> = {
  AgentRequest: AgentRequestSchema,
  AgentResponse: AgentResponseSchema,
  AuditReport: AuditReportSchema,
  BiologicalState: BiologicalStateSchema,
  CheckIn: CheckInSchema,
  GroceryItem: GroceryItemSchema,
  Ingredient: IngredientSchema,
  KnowledgeContent: KnowledgeContentSchema,
  Meal: MealSchema,
  MenuDay: MenuDaySchema,
  RiskProfile: RiskProfileSchema,
  SafetyEvaluation: SafetyEvaluationSchema,
  SupplementFactSheet: SupplementFactSheetSchema,
  TriageInput: TriageInputSchema,
  WeeklyNutritionPlan: WeeklyNutritionPlanSchema,
  WorkoutPrescription: WorkoutPrescriptionSchema,
};
