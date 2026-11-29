import type { ZodType } from 'zod';
import { AgentRequestSchema } from './agent-request.ts';
import { AgentResponseSchema } from './agent-response.ts';
import { AuditReportSchema } from './audit-report.ts';
import { WellnessStateSchema } from './wellness-state.ts';
import { CheckInSchema } from './check-in.ts';
import { GroceryItemSchema } from './grocery-item.ts';
import { IngredientSchema } from './ingredient.ts';
import { MealSchema, MenuDaySchema } from './menu.ts';
import { WeeklyNutritionPlanSchema } from './weekly-nutrition-plan.ts';
import { WorkoutPlanSchema } from './workout-plan.ts';

export * from './agent-request.ts';
export * from './agent-response.ts';
export * from './audit-report.ts';
export * from './wellness-state.ts';
export * from './check-in.ts';
export * from './grocery-item.ts';
export * from './ingredient.ts';
export * from './menu.ts';
export * from './primitives.ts';
export * from './user-text.ts';
export * from './weekly-nutrition-plan.ts';
export * from './workout-plan.ts';

/** Wire contracts shared with the native apps, exported as JSON Schema to `shared/contracts/schemas/`. */
export const CONTRACT_SCHEMAS: Readonly<Record<string, ZodType>> = {
  AgentRequest: AgentRequestSchema,
  AgentResponse: AgentResponseSchema,
  AuditReport: AuditReportSchema,
  WellnessState: WellnessStateSchema,
  CheckIn: CheckInSchema,
  GroceryItem: GroceryItemSchema,
  Ingredient: IngredientSchema,
  Meal: MealSchema,
  MenuDay: MenuDaySchema,
  WeeklyNutritionPlan: WeeklyNutritionPlanSchema,
  WorkoutPlan: WorkoutPlanSchema,
};
