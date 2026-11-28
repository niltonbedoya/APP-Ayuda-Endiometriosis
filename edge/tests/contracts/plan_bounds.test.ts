import { describe, expect, it } from 'vitest';
import { auditArtifact } from '../../src/agents/index.ts';
import {
  AgentRequestSchema,
  IngredientSchema,
  MAX_GROCERY_ITEMS,
  MAX_INGREDIENTS_PER_MEAL,
  MAX_MEALS_PER_DAY,
  MAX_MICROBIOTA_TAGS,
  MAX_NAME_CHARS,
  MAX_SEASONALITY_NOTES,
  MAX_TEXT_CHARS,
  MealSchema,
  MenuDaySchema,
  WeeklyNutritionPlanSchema,
} from '../../src/core/contracts/index.ts';
import { groceryItem, ingredient, issues, meal, menuDay, weeklyNutritionPlan } from '../fixtures/contracts.ts';
import { fullWeekPlan, replaceRequest } from '../fixtures/nutrition.ts';

const many = <T>(count: number, item: T): T[] => Array.from({ length: count }, () => item);

describe('nutrition plan bounds (R1): the prompt is never bounded by bytes alone', () => {
  it('pins the bounds', () => {
    expect({
      MAX_MEALS_PER_DAY,
      MAX_INGREDIENTS_PER_MEAL,
      MAX_MICROBIOTA_TAGS,
      MAX_SEASONALITY_NOTES,
      MAX_NAME_CHARS,
      MAX_TEXT_CHARS,
      MAX_GROCERY_ITEMS,
    }).toStrictEqual({
      MAX_MEALS_PER_DAY: 6,
      MAX_INGREDIENTS_PER_MEAL: 25,
      MAX_MICROBIOTA_TAGS: 10,
      MAX_SEASONALITY_NOTES: 10,
      MAX_NAME_CHARS: 120,
      MAX_TEXT_CHARS: 300,
      MAX_GROCERY_ITEMS: 7 * 6 * 25,
    });
  });

  it.each([
    ['meals per day', MenuDaySchema, (n: number) => ({ ...menuDay, meals: many(n, meal) }), 6, 'meals:too_big'],
    ['ingredients per meal', MealSchema, (n: number) => ({ ...meal, ingredients: many(n, ingredient) }), 25, 'ingredients:too_big'],
    ['microbiota tags', MealSchema, (n: number) => ({ ...meal, microbiota_tags: many(n, 'fibra') }), 10, 'microbiota_tags:too_big'],
    ['meal name chars', MealSchema, (n: number) => ({ ...meal, name: 'a'.repeat(n) }), 120, 'name:too_big'],
    ['ingredient name chars', IngredientSchema, (n: number) => ({ ...ingredient, name: 'a'.repeat(n) }), 120, 'name:too_big'],
    ['microbiota tag chars', MealSchema, (n: number) => ({ ...meal, microbiota_tags: ['a'.repeat(n)] }), 300, 'microbiota_tags.0:too_big'],
    [
      'seasonality notes',
      WeeklyNutritionPlanSchema,
      (n: number) => ({ ...weeklyNutritionPlan, seasonality_notes: many(n, 'Otoño') }),
      10,
      'seasonality_notes:too_big',
    ],
    [
      'seasonality note chars',
      WeeklyNutritionPlanSchema,
      (n: number) => ({ ...weeklyNutritionPlan, seasonality_notes: ['a'.repeat(n)] }),
      300,
      'seasonality_notes.0:too_big',
    ],
    [
      'grocery items',
      WeeklyNutritionPlanSchema,
      (n: number) => ({ ...weeklyNutritionPlan, grocery_list: many(n, groceryItem) }),
      7 * 6 * 25,
      'grocery_list:too_big',
    ],
  ] as const)('bounds %s at %#', (_label, schema, build, max, issue) => {
    expect(issues(schema, build(max))).toStrictEqual([]);
    expect(issues(schema, build(max + 1))).toContain(issue);
  });

  it('still accepts the heavy full-week fixture, also as a replace request', () => {
    expect(issues(WeeklyNutritionPlanSchema, fullWeekPlan())).toStrictEqual([]);
    expect(issues(AgentRequestSchema, { ...replaceRequest, current_plan: fullWeekPlan() })).toStrictEqual([]);
  });

  it('rejects an over-bounded current plan in a replace request', () => {
    const plan = { ...fullWeekPlan(), seasonality_notes: many(11, 'Otoño') };
    expect(issues(AgentRequestSchema, { ...replaceRequest, current_plan: plan })).toStrictEqual([
      'current_plan.seasonality_notes:too_big',
    ]);
  });

  it('approves the largest plan the bounds allow: its recomputed grocery list always fits', () => {
    // 7 days x 6 meals x 25 distinct ingredients = 1050 grocery lines; the LLM list itself is empty.
    const days = [1, 2, 3, 4, 5, 6, 7].map((day_index) => ({
      day_index,
      enabled: true,
      meals: Array.from({ length: 6 }, (_, m) => ({
        ...meal,
        name: `Plato ${day_index}-${m}`,
        ingredients: Array.from({ length: 25 }, (_, i) => ({ ...ingredient, name: `Ingrediente ${day_index}-${m}-${i}` })),
      })),
    }));
    const report = auditArtifact(
      'WEEKLY_NUTRITION_PLAN',
      { days, grocery_list: [], seasonality_notes: [] },
      { traffic_light_status: 'GREEN', required_disclaimers: ['GENERAL_NOT_MEDICAL_ADVICE'] },
    );
    expect(report).toMatchObject({ status: 'APPROVED', contract_violations: [] });
    expect((report.payload as { grocery_list: unknown[] }).grocery_list).toHaveLength(MAX_GROCERY_ITEMS);
  });
});
