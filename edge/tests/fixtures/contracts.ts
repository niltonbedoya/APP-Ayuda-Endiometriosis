import type { ZodType } from 'zod';
import type {
  AuditReport,
  BiologicalState,
  CheckIn,
  GroceryItem,
  Ingredient,
  Meal,
  MenuDay,
  SafetyEvaluation,
  SupplementFactSheet,
  WeeklyNutritionPlan,
  WorkoutPrescription,
} from '../../src/core/contracts/index.ts';

/** Returns `path:code` for every issue, or an empty list when the value parses. */
export function issues(schema: ZodType, value: unknown): string[] {
  const result = schema.safeParse(value);
  if (result.success) return [];
  return result.error.issues.map((issue) => `${issue.path.map(String).join('.')}:${issue.code}`);
}

export const checkIn: CheckIn = {
  pain_score: 3,
  pain_onset: 'GRADUAL',
  energy: 4,
  bloating: 1,
  bleeding_level: 'LIGHT',
  symptoms: [],
};

export const safetyEvaluation: SafetyEvaluation = {
  status: 'SAFE',
  alert_level: 'INFO',
  emergency_reasons: [],
  warning_reasons: [],
  required_disclaimers: ['GENERAL_NOT_MEDICAL_ADVICE'],
};

export const biologicalState: BiologicalState = {
  current_phase: 'LUTEAL',
  traffic_light_status: 'YELLOW',
  cycle_day: 24,
  confidence_score: 0.72,
  projected_risk_window: { start_day: 26, end_day: 29, risk_intensity: 'HIGH' },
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

export const workoutPrescription: WorkoutPrescription = {
  modality: 'RESTORATIVE',
  exercises: [
    {
      exercise_id: 'diaphragmatic_breathing',
      name: 'Respiración diafragmática',
      biomechanical_target: 'diaphragm and pelvic floor coordination',
      sets: 3,
      reps_or_duration: '60 s',
      video_ref: 'catalog/diaphragmatic_breathing',
      safety_notes: 'Detente si aumenta el dolor.',
      load_tags: [],
    },
  ],
  contraindicated_movements: ['Abdominales con carga'],
};

export const supplementFactSheet: SupplementFactSheet = {
  compound: 'Cúrcuma (curcumina)',
  biological_target: 'Vía inflamatoria NF-κB',
  evidence_level: 'PRELIMINARY',
  suggested_bioavailability_notes: 'Se absorbe mejor con grasa y pimienta negra.',
  warnings: ['Puede interactuar con anticoagulantes.'],
  mandatory_disclaimer: 'Información general; no sustituye el consejo de tu equipo médico.',
};

export const auditReport: AuditReport = {
  status: 'APPROVED',
  contract_violations: [],
  safety_violations: [],
  atomic_parity_verified: true,
  payload: workoutPrescription,
};
