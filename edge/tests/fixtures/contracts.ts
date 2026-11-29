import type { ZodType } from 'zod';
import type {
  AuditReport,
  WellnessState,
  CheckIn,
  GroceryItem,
  Ingredient,
  Meal,
  MenuDay,
  WeeklyNutritionPlan,
  WorkoutPlan,
} from '../../src/core/contracts/index.ts';

/** Returns `path:code` for every issue, or an empty list when the value parses. */
export function issues(schema: ZodType, value: unknown): string[] {
  const result = schema.safeParse(value);
  if (result.success) return [];
  return result.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`);
}

export const checkIn: CheckIn = {
  discomfort: 3,
  energy: 4,
  bloating: 1,
  flow_level: 'LIGHT',
};

export const wellnessState: WellnessState = {
  current_phase: 'LUTEAL',
  traffic_light_status: 'YELLOW',
  cycle_day: 24,
  estimate_confidence: 0.72,
  projected_low_energy_window: { start_day: 26, end_day: 29, intensity: 'HIGH' },
};

export const ingredient: Ingredient = { name: 'Calabaza', quantity: 0.5, unit: 'kg', category: 'PRODUCE' };

export const meal: Meal = {
  name: 'Crema de calabaza',
  ingredients: [ingredient],
  microbiota_tags: ['fibra prebiótica'],
  digestive_tags: {
    gluten: false,
    dairy_casein: false,
    histamine: 'LOW',
    legumes_lectins: false,
    fodmap: 'MEDIUM',
  },
};

export const menuDay: MenuDay = { day_index: 1, enabled: true, meals: [meal], batch_cooking_flag: true };

export const groceryItem: GroceryItem = {
  item: 'calabaza',
  display_name: 'Calabaza',
  quantity: 500,
  unit: 'g',
  category: 'PRODUCE',
  checked: false,
  sources: ['Crema de calabaza'],
};

export const weeklyNutritionPlan: WeeklyNutritionPlan = {
  days: [menuDay],
  grocery_list: [groceryItem],
  seasonality_notes: ['La calabaza está en temporada en otoño.'],
};

export const workoutPlan: WorkoutPlan = {
  modality: 'GENTLE',
  exercises: [
    {
      exercise_id: 'diaphragmatic_breathing',
      name: 'Respiración diafragmática',
      biomechanical_target: 'diaphragm and pelvic floor coordination',
      sets: 3,
      reps_or_duration: '60 s',
      video_ref: 'catalog/diaphragmatic_breathing',
      movement_notes: 'Detente si notas más molestia.',
      load_tags: [],
    },
  ],
  intensity_guidelines: ['Abdominales con carga'],
};

export const auditReport: AuditReport = {
  status: 'APPROVED',
  contract_violations: [],
  safety_violations: [],
  atomic_parity_verified: true,
  payload: workoutPlan,
};
