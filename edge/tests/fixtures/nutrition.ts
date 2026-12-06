import type {
  AgentRequest,
  CyclePhase,
  Ingredient,
  Meal,
  MenuDay,
  WeeklyNutritionPlan,
} from '../../src/core/contracts/index.ts';
import { consolidateGroceries } from '../../src/core/safety/index.ts';
import { checkIn } from './contracts.ts';

const TAGS: Meal['digestive_tags'] = {
  gluten: false,
  dairy_casein: false,
  histamine: 'LOW',
  legumes_lectins: false,
  fodmap: 'LOW',
};

function mealOf(name: string, ingredients: Ingredient[], slot?: Meal['slot'], tags: Meal['digestive_tags'] = TAGS): Meal {
  return { name, ingredients, microbiota_tags: ['fibra prebiótica'], digestive_tags: tags, ...(slot === undefined ? {} : { slot }) };
}

export const breakfast = mealOf('Gachas de avena con pera', [
  { name: 'Copos de avena', quantity: 60, unit: 'g', category: 'GRAINS' },
  { name: 'Pera', quantity: 1, unit: 'unit', category: 'FRUIT' },
], 'BREAKFAST');

export const dinner = mealOf('Salmón al horno con calabaza', [
  { name: 'Salmón', quantity: 150, unit: 'g', category: 'FISH' },
  { name: 'Calabaza', quantity: 0.2, unit: 'kg', category: 'PRODUCE' },
], 'DINNER');

export const lunch = mealOf('Crema de calabaza', [{ name: 'Calabaza', quantity: 300, unit: 'g', category: 'PRODUCE' }], 'LUNCH');

/** The meal a replacement puts at `replaceTarget`. */
export const replacementMeal = mealOf('Merluza al vapor con boniato', [
  { name: 'Merluza', quantity: 150, unit: 'g', category: 'FISH' },
  { name: 'Boniato', quantity: 200, unit: 'g', category: 'PRODUCE' },
], 'DINNER');

const days: MenuDay[] = [
  { day_index: 1, enabled: true, meals: [breakfast, dinner], batch_cooking_flag: false },
  { day_index: 2, enabled: true, meals: [lunch] },
];

/**
 * The app's active plan, with its device-side grocery list: `calabaza` is already ticked off, so a
 * recomputation must carry `checked` over.
 */
export const currentPlan: WeeklyNutritionPlan = {
  days,
  grocery_list: consolidateGroceries(days).map((line) => (line.item === 'calabaza' ? { ...line, checked: true } : line)),
  seasonality_notes: ['La calabaza está en temporada en otoño.'],
};

/** Replaces the dinner of day 1 (position 0, meal 1). */
export const replaceTarget = { day_index: 1, meal_index: 1 } as const;

export const replaceRequest: AgentRequest = {
  type: 'NUTRITION_REPLACE',
  checkin: checkIn,
  current_phase: 'LUTEAL',
  current_plan: currentPlan,
  replace_target: replaceTarget,
  message: 'Prefiero pescado blanco en la cena',
};

/** A copy of `plan` with `meal` at `days[dayPosition].meals[mealIndex]` and an empty (LLM) grocery list. */
export function withMeal(plan: WeeklyNutritionPlan, dayPosition: number, mealIndex: number, meal: Meal): WeeklyNutritionPlan {
  return {
    ...plan,
    grocery_list: [],
    days: plan.days.map((day, position) =>
      position === dayPosition ? { ...day, meals: day.meals.map((m, index) => (index === mealIndex ? meal : m)) } : day,
    ),
  };
}

/** The candidate a well-behaved model returns for `replaceRequest`. */
export const replacedPlan = withMeal(currentPlan, 0, 1, replacementMeal);

const PHASES: readonly CyclePhase[] = ['MENSTRUAL', 'FOLLICULAR', 'OVULATORY', 'LUTEAL'];

/**
 * A deliberately heavy 7-day plan to size the gateway body limit for `NUTRITION_REPLACE`: 5 meals a day,
 * 10 ingredients each with long Spanish names (50 distinct grocery lines, each with 7 sources), three
 * microbiota tags per meal and three seasonality notes.
 */
export function fullWeekPlan(): WeeklyNutritionPlan {
  const week: MenuDay[] = Array.from({ length: 7 }, (_, d) => ({
    day_index: d + 1,
    enabled: true,
    batch_cooking_flag: d % 2 === 0,
    meals: Array.from({ length: 5 }, (_, m) => ({
      name: `Plato antiinflamatorio de temporada número ${d + 1}-${m + 1} con verduras asadas`,
      ingredients: Array.from({ length: 10 }, (_, i) => ({
        name: `Ingrediente ecológico de proximidad ${m + 1}-${i + 1} (${PHASES[i % 4]?.toLowerCase()})`,
        quantity: 125.75,
        unit: 'g' as const,
        category: 'PRODUCE' as const,
      })),
      microbiota_tags: ['fibra prebiótica fermentable', 'polifenoles de frutos rojos', 'omega-3 de origen marino'],
      digestive_tags: { ...TAGS, histamine: 'MEDIUM' as const, fodmap: 'HIGH' as const },
    })),
  }));
  return {
    days: week,
    grocery_list: consolidateGroceries(week),
    seasonality_notes: [
      'La calabaza, el boniato y la granada están en plena temporada en otoño en la península.',
      'Las setas de temporada aportan fibra y se pueden cocinar en tanda para varios días.',
      'Los cítricos empiezan su temporada y combinan bien con verduras de hoja verde.',
    ],
  };
}

/** Plain ingredients of a day, one per meal slot; the fish and nut variants below are added on top. */
const smallFish = (name: string): Ingredient => ({ name, quantity: 120, unit: 'g', category: 'FISH' });
const nuts = (name: string): Ingredient => ({ name, quantity: 30, unit: 'g', category: 'NUTS' });
/** Canned, cured or smoked fish is HIGH histamine (the tags stay honest). */
const FISH_TAGS: Meal['digestive_tags'] = { ...TAGS, histamine: 'HIGH' };

/** The three small-fish dinners of the week (days 2, 4 and 6) and the four nut breakfasts (days 1, 3, 5, 7). */
const FISH_DINNERS: readonly string[] = ['Sardinas', 'Boquerones', 'Caballa'];
const NUT_BREAKFASTS: readonly string[] = ['Nueces', 'Almendras', 'Avellanas', 'Semillas de lino'];

/** The three slotted meals of day `d` (0-based), every name unique across the week. */
export function slottedMealsOfDay(d: number): Meal[] {
  const fishIndex = d % 2 === 1 && d < 6 ? (d - 1) / 2 : -1;
  const nutIndex = d % 2 === 0 ? d / 2 : -1;
  const morning = [{ name: 'Copos de avena', quantity: 60, unit: 'g' as const, category: 'GRAINS' as const }];
  return [
    mealOf(
      `Desayuno de temporada ${d + 1}`,
      nutIndex < 0 ? morning : [...morning, nuts(NUT_BREAKFASTS[nutIndex]!)],
      'BREAKFAST',
    ),
    mealOf(`Legumbres con verduras ${d + 1}`, [{ name: 'Garbanzos', quantity: 150, unit: 'g', category: 'LEGUMES' }], 'LUNCH'),
    fishIndex < 0
      ? mealOf(`Cena de verduras asadas ${d + 1}`, [{ name: 'Calabacín', quantity: 200, unit: 'g', category: 'PRODUCE' }], 'DINNER')
      : mealOf(`${FISH_DINNERS[fishIndex]!} al horno ${d + 1}`, [smallFish(FISH_DINNERS[fishIndex]!)], 'DINNER', FISH_TAGS),
  ];
}

/**
 * A well-formed `n`-day plan, day_index 1..n in order, three slotted meals a day (BREAKFAST, LUNCH, DINNER),
 * no meal name repeated, with its grocery list consolidated: what a well-behaved planner returns for a
 * `day_count` of `n` (7 without `projected_phases`).
 */
export function planOfDays(n: number): WeeklyNutritionPlan {
  const planDays: MenuDay[] = Array.from({ length: n }, (_, d) => ({
    day_index: d + 1,
    enabled: true,
    meals: slottedMealsOfDay(d),
    batch_cooking_flag: false,
  }));
  return {
    days: planDays,
    grocery_list: consolidateGroceries(planDays),
    seasonality_notes: ['La calabaza está en temporada en otoño.'],
  };
}

/** The 7-day plan a `NUTRITION_PLAN` without `projected_phases` asks for. */
export const weekPlan = planOfDays(7);
