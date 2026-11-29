import { describe, expect, it } from 'vitest';
import { type AuditContext, auditArtifact, supplementDrugDoseViolations } from '../../src/agents/index.ts';
import type { WeeklyNutritionPlan, WorkoutPrescription } from '../../src/core/contracts/index.ts';
import { meal, weeklyNutritionPlan, workoutPrescription } from '../fixtures/contracts.ts';

/**
 * WEL-4: no supplement, drug or dose is named or recommended, in any form. The auditor rejects a plan or a
 * workout whose user-visible strings name one, so the orchestrator retries or falls back (SAF-7).
 */
const green: AuditContext = { traffic_light_status: 'GREEN' };

const planWithMealName = (name: string): WeeklyNutritionPlan => ({
  ...weeklyNutritionPlan,
  days: [{ ...weeklyNutritionPlan.days[0]!, meals: [{ ...meal, name }] }],
});

const codesFor = (text: string): string[] => supplementDrugDoseViolations({ text });

describe('WEL-4: the four spec examples', () => {
  it.each([
    ['NAC por la mañana', 'SUPPLEMENT_TERM:text'],
    ['Cúrcuma en cápsulas con la comida', 'SUPPLEMENT_TERM:text'],
    ['Añade magnesio a la cena', 'SUPPLEMENT_TERM:text'],
    ['Toma 300 mg con el desayuno', 'DOSE_LANGUAGE:AMOUNT_WITH_UNIT:text'],
  ])('rejects a plan naming %j', (text, code) => {
    expect(codesFor(text)).toContain(code);
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', planWithMealName(text), green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.payload).toBeNull();
    expect(report.safety_violations).toContain(code.replace(':text', ':days.0.meals.0.name'));
  });
});

describe('WEL-4: supplement terms (whole words, any case or accent)', () => {
  it.each([
    'Un suplemento de hierro',
    'SUPLEMENTOS naturales',
    'complemento alimenticio',
    'Complementos alimenticios',
    'una cápsula',
    'CAPSULAS',
    'un comprimido',
    'comprimidos efervescentes',
    'una pastilla',
    'pastillas',
    'nac',
    'N-acetilcisteína',
    'n acetilcisteina',
    'bisglicinato',
    'citrato de magnesio',
    'MAGNESIO',
    'cúrcuma en cápsulas',
    'curcuma en capsula',
    'extracto de jengibre',
    'fitoterapia',
    'probiótico en cápsulas',
    'probióticos en cápsulas',
    'vitamina en suplemento',
    'vitaminas en suplemento',
    'omega-3 en cápsulas',
    'omega-3 en perlas',
    'perlas de omega-3',
    'suplementación con hierro',
    'Suplementaciones',
    'complementos alimentarios',
    'extracto seco de cúrcuma',
    'melatonina',
    'creatina',
  ])('flags %j', (text) => {
    expect(codesFor(text)).toContain('SUPPLEMENT_TERM:text');
  });
});

describe('WEL-4: drug terms', () => {
  it.each([
    'un fármaco',
    'farmacos',
    'medicamento',
    'Medicamentos',
    'tu medicación',
    'ibuprofeno',
    'Paracetamol',
    'naproxeno',
    'un AINE',
    'AINEs',
    'aines',
    'analgésico',
    'analgesicos',
    'anticonceptivo',
    'anticonceptivos',
    'anticoagulante',
    'Anticoagulantes',
    'anticonceptiva',
    'la píldora anticonceptiva',
    'toma la píldora',
    'píldoras',
    'terapia hormonal',
    'tratamientos hormonales',
    'hormonas sintéticas',
    'hormonas en pastillas',
    'progestágeno',
    'progestagenos',
    'un antiinflamatorio no esteroideo',
  ])('flags %j', (text) => {
    expect(codesFor(text)).toContain('DRUG_TERM:text');
  });
});

describe('WEL-4: doses', () => {
  it.each([
    ['la dosis', 'DOSE_OF'],
    ['Dosis', 'DOSE_OF'],
    ['300 mg', 'AMOUNT_WITH_UNIT'],
    ['300mg', 'AMOUNT_WITH_UNIT'],
    ['200 mcg', 'AMOUNT_WITH_UNIT'],
    ['200mcg', 'AMOUNT_WITH_UNIT'],
    ['50 µg', 'AMOUNT_WITH_UNIT'],
    ['50µg', 'AMOUNT_WITH_UNIT'],
    ['50 μg', 'AMOUNT_WITH_UNIT'],
    ['1000 UI', 'AMOUNT_WITH_UNIT'],
    ['1000UI', 'AMOUNT_WITH_UNIT'],
    ['400 IU', 'AMOUNT_WITH_UNIT'],
    ['400IU', 'AMOUNT_WITH_UNIT'],
  ])('flags %j as %s', (text, rule) => {
    expect(codesFor(text)).toContain(`DOSE_LANGUAGE:${rule}:text`);
  });
});

describe('WEL-4: real food stays allowed', () => {
  it.each([
    '200 g de lentejas',
    '200g de lentejas',
    '250 ml de caldo',
    '1,5 kg de calabaza',
    'una pizca de cúrcuma',
    'Cúrcuma y jengibre al gusto',
    'menú antiinflamatorio',
    'Nutrición antiinflamatoria',
    'cocina antiinflamatoria de temporada',
    'Rico en omega-3 y fibra',
    'Yogur natural con probióticos',
    'Nacer, crecer: la temporada de la calabaza',
    'pollo ecológico sin hormonas añadidas',
    'Las hormonas cambian en la fase lútea',
    'unas gotas de extracto de vainilla',
    'café en cápsulas',
    'una pastilla de caldo',
    'dos gotas de limón',
    'un sobre de levadura química',
  ])('allows %j', (text) => {
    expect(codesFor(text)).toEqual([]);
  });

  it('approves the fixture plan, with its numeric quantities', () => {
    expect(auditArtifact('WEEKLY_NUTRITION_PLAN', weeklyNutritionPlan, green).status).toBe('APPROVED');
  });
});

describe('WEL-4: every user-visible string of a plan or a workout', () => {
  it('reports ingredient names, tags, notes and the derived grocery list by JSON path', () => {
    const plan: WeeklyNutritionPlan = {
      ...weeklyNutritionPlan,
      days: [
        {
          ...weeklyNutritionPlan.days[0]!,
          meals: [{ ...meal, ingredients: [{ ...meal.ingredients[0]!, name: 'Cápsulas de omega-3' }], microbiota_tags: ['probióticos en cápsulas'] }],
        },
      ],
      seasonality_notes: ['Sin ibuprofeno.'],
    };
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', plan, green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.safety_violations).toEqual([
      'DRUG_TERM:seasonality_notes.0',
      'SUPPLEMENT_TERM:days.0.meals.0.ingredients.0.name',
      'SUPPLEMENT_TERM:days.0.meals.0.microbiota_tags.0',
      'SUPPLEMENT_TERM:grocery_list.0.display_name',
      'SUPPLEMENT_TERM:grocery_list.0.item',
    ]);
  });

  it('rejects a workout whose exercise notes name a drug or a dose', () => {
    const workout: WorkoutPrescription = {
      ...workoutPrescription,
      exercises: [{ ...workoutPrescription.exercises[0]!, safety_notes: 'Antes, un analgésico de 400 mg.' }],
    };
    const report = auditArtifact('WORKOUT_PRESCRIPTION', workout, green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.payload).toBeNull();
    expect(report.safety_violations).toEqual(
      expect.arrayContaining(['DOSE_LANGUAGE:AMOUNT_WITH_UNIT:exercises.0.safety_notes', 'DRUG_TERM:exercises.0.safety_notes']),
    );
  });
});
