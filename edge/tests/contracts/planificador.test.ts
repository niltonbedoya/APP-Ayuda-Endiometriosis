import { describe, expect, it } from 'vitest';
import {
  GroceryItemSchema,
  IngredientSchema,
  MealSchema,
  MenuDaySchema,
  WeeklyNutritionPlanSchema,
} from '../../src/core/contracts/index.ts';
import { groceryItem, ingredient, issues, meal, menuDay, weeklyNutritionPlan } from '../fixtures/contracts.ts';

describe('WeeklyNutritionPlan contract', () => {
  it('accepts a valid plan', () => {
    expect(issues(WeeklyNutritionPlanSchema, weeklyNutritionPlan)).toEqual([]);
  });

  it('rejects free-text grocery quantities from the bootstrap draft', () => {
    const list = [{ ...groceryItem, quantity: '500' }];
    expect(issues(WeeklyNutritionPlanSchema, { ...weeklyNutritionPlan, grocery_list: list })).toEqual([
      'grocery_list.0.quantity:invalid_type',
    ]);
  });

  it('rejects plain-string ingredients from the bootstrap draft', () => {
    const days = [{ ...menuDay, meals: [{ ...meal, ingredients: ['calabaza'] }] }];
    expect(issues(WeeklyNutritionPlanSchema, { ...weeklyNutritionPlan, days })).toEqual([
      'days.0.meals.0.ingredients.0:invalid_type',
    ]);
  });

  it('rejects more than seven days', () => {
    const days = Array.from({ length: 8 }, () => menuDay);
    expect(issues(WeeklyNutritionPlanSchema, { ...weeklyNutritionPlan, days })).toEqual(['days:too_big']);
  });

  it('rejects unknown keys', () => {
    expect(issues(WeeklyNutritionPlanSchema, { ...weeklyNutritionPlan, budget: 50 })).toEqual([
      ':unrecognized_keys',
    ]);
  });
});

describe('MenuDay contract', () => {
  it('accepts a day without batch cooking flag', () => {
    const { batch_cooking_flag: _omitted, ...day } = menuDay;
    expect(issues(MenuDaySchema, day)).toEqual([]);
  });

  it.each([
    ['day index 0', { day_index: 0 }, 'day_index:too_small'],
    ['day index 8', { day_index: 8 }, 'day_index:too_big'],
    ['missing enabled flag', { enabled: undefined }, 'enabled:invalid_type'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(MenuDaySchema, { ...menuDay, ...override })).toEqual([expected]);
  });
});

describe('Meal contract', () => {
  it('accepts a valid meal', () => {
    expect(issues(MealSchema, meal)).toEqual([]);
  });

  it('rejects an unknown histamine level', () => {
    const digestive_tags = { ...meal.digestive_tags, histamine: 'NONE' };
    expect(issues(MealSchema, { ...meal, digestive_tags })).toEqual(['digestive_tags.histamine:invalid_value']);
  });

  it.each(['BREAKFAST', 'LUNCH', 'DINNER'])('accepts the %s slot', (slot) => {
    expect(issues(MealSchema, { ...meal, slot })).toEqual([]);
  });

  it('accepts a meal without a slot (plans stored before slots existed)', () => {
    expect(meal).not.toHaveProperty('slot');
    expect(issues(MealSchema, meal)).toEqual([]);
  });

  it('rejects an unknown slot', () => {
    expect(issues(MealSchema, { ...meal, slot: 'SNACK' })).toEqual(['slot:invalid_value']);
  });

  it('requires every digestive tag', () => {
    const { gluten: _omitted, ...digestive_tags } = meal.digestive_tags;
    expect(issues(MealSchema, { ...meal, digestive_tags })).toEqual(['digestive_tags.gluten:invalid_type']);
  });
});

describe('Ingredient contract', () => {
  it('accepts a valid ingredient', () => {
    expect(issues(IngredientSchema, ingredient)).toEqual([]);
  });

  it.each([
    ['zero quantity', { quantity: 0 }, 'quantity:too_small'],
    ['unknown unit', { unit: 'cup' }, 'unit:invalid_value'],
    ['unknown category', { category: 'SWEETS' }, 'category:invalid_value'],
    ['blank name', { name: '   ' }, 'name:custom'],
    ['symbols-only name', { name: '!!!' }, 'name:custom'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(IngredientSchema, { ...ingredient, ...override })).toEqual([expected]);
  });
});

describe('GroceryItem contract', () => {
  it('accepts a valid item', () => {
    expect(issues(GroceryItemSchema, groceryItem)).toEqual([]);
  });

  it('accepts a zero quantity (a tiny total rounded to 2 decimals)', () => {
    expect(issues(GroceryItemSchema, { ...groceryItem, quantity: 0 })).toEqual([]);
  });

  it.each([
    ['a non-base unit (kg is converted to g)', { unit: 'kg' }, 'unit:invalid_value'],
    ['a negative quantity', { quantity: -1 }, 'quantity:too_small'],
    ['missing checked flag', { checked: undefined }, 'checked:invalid_type'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(GroceryItemSchema, { ...groceryItem, ...override })).toEqual([expected]);
  });
});
