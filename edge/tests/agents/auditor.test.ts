import { describe, expect, it } from 'vitest';
import { type AuditContext, auditArtifact, doseLanguageViolations } from '../../src/agents/index.ts';
import type { Disclaimer, WeeklyNutritionPlan, WorkoutPrescription } from '../../src/core/contracts/index.ts';
import { consolidateGroceries } from '../../src/core/safety/index.ts';
import { supplementFactSheet, weeklyNutritionPlan, workoutPrescription } from '../fixtures/contracts.ts';

const green: AuditContext = { traffic_light_status: 'GREEN', required_disclaimers: ['GENERAL_NOT_MEDICAL_ADVICE'] };
const red: AuditContext = { ...green, traffic_light_status: 'RED' };

const strength: WorkoutPrescription = {
  modality: 'STRENGTH',
  exercises: [
    {
      ...workoutPrescription.exercises[0]!,
      exercise_id: 'dumbbell_romanian_deadlift',
      name: 'Sentadilla',
      video_ref: 'catalog/dumbbell_romanian_deadlift',
      load_tags: ['HEAVY_LOAD', 'HIGH_INTRA_ABDOMINAL_PRESSURE'],
    },
  ],
  contraindicated_movements: [],
};

describe('auditor: Zod contract', () => {
  it('rejects an artifact that breaks its contract, never passing it through', () => {
    const report = auditArtifact('WORKOUT_PRESCRIPTION', { ...workoutPrescription, modality: 'CARDIO', extra: 1 }, green);
    expect(report).toStrictEqual({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: [':unrecognized_keys', 'modality:invalid_value'],
      safety_violations: [],
      atomic_parity_verified: false,
      payload: null,
    });
  });

  it.each([
    ['WEEKLY_NUTRITION_PLAN', weeklyNutritionPlan],
    ['WORKOUT_PRESCRIPTION', strength],
    ['SUPPLEMENT_FACT_SHEET', supplementFactSheet],
  ] as const)('approves a valid %s', (kind, artifact) => {
    const report = auditArtifact(kind, artifact, green);
    expect(report.status).toBe('APPROVED');
    expect(report.contract_violations).toEqual([]);
    expect(report.safety_violations).toEqual([]);
  });

  it('rejects a non-object candidate', () => {
    expect(auditArtifact('SUPPLEMENT_FACT_SHEET', 'raw text', green)).toMatchObject({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: [':invalid_type'],
      payload: null,
    });
  });
});

describe('auditor: SAF-3 workout gate', () => {
  it('rejects strength and loaded exercises on RED', () => {
    const report = auditArtifact('WORKOUT_PRESCRIPTION', strength, red);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.safety_violations).toEqual(['FORBIDDEN_LOAD_ON_RED:Sentadilla', 'MODALITY_MISMATCH', 'STRENGTH_ON_RED']);
    expect(report.payload).toBeNull();
  });

  it('rejects a loaded catalog exercise hidden in a restorative session on RED', () => {
    const hidden: WorkoutPrescription = {
      ...workoutPrescription,
      exercises: [{ ...workoutPrescription.exercises[0]!, exercise_id: 'forearm_plank', name: 'Plancha', load_tags: [] }],
    };
    expect(auditArtifact('WORKOUT_PRESCRIPTION', hidden, red).safety_violations).toEqual([
      'CATALOG_MODALITY:forearm_plank',
      'FORBIDDEN_LOAD_ON_RED:Plancha',
    ]);
  });

  it('overwrites model load tags and video refs from the catalog in the approved payload (P6-S3)', () => {
    const tagged: WorkoutPrescription = {
      ...workoutPrescription,
      exercises: [{ ...workoutPrescription.exercises[0]!, load_tags: ['IMPACT'], video_ref: 'https://example.invalid/v' }],
    };
    const report = auditArtifact('WORKOUT_PRESCRIPTION', tagged, red);
    expect(report.status).toBe('APPROVED');
    expect(report.payload).toStrictEqual(workoutPrescription);
  });

  it('rejects an id outside the catalog', () => {
    const unknown: WorkoutPrescription = {
      ...workoutPrescription,
      exercises: [{ ...workoutPrescription.exercises[0]!, exercise_id: 'burpees' }],
    };
    expect(auditArtifact('WORKOUT_PRESCRIPTION', unknown, red).safety_violations).toEqual(['UNKNOWN_EXERCISE:burpees']);
  });

  it('applies the pregnancy load rule only when the context says pregnant', () => {
    expect(auditArtifact('WORKOUT_PRESCRIPTION', strength, { ...green, pregnant: true }).safety_violations).toEqual([
      'PREGNANCY_LOAD:dumbbell_romanian_deadlift',
    ]);
    expect(auditArtifact('WORKOUT_PRESCRIPTION', strength, { ...green, pregnant: false }).status).toBe('APPROVED');
  });

  it('approves restorative work on RED and strength on GREEN or YELLOW', () => {
    expect(auditArtifact('WORKOUT_PRESCRIPTION', workoutPrescription, red).status).toBe('APPROVED');
    expect(auditArtifact('WORKOUT_PRESCRIPTION', strength, green).status).toBe('APPROVED');
    expect(auditArtifact('WORKOUT_PRESCRIPTION', strength, { ...green, traffic_light_status: 'YELLOW' }).status).toBe(
      'APPROVED',
    );
  });

  it('marks parity as not applicable (false) outside nutrition plans', () => {
    expect(auditArtifact('WORKOUT_PRESCRIPTION', workoutPrescription, green).atomic_parity_verified).toBe(false);
  });
});

describe('auditor: SAF-4 grocery parity', () => {
  it('replaces a wrong LLM grocery list with the recomputed one', () => {
    const wrong: WeeklyNutritionPlan = {
      ...weeklyNutritionPlan,
      grocery_list: [
        { ...weeklyNutritionPlan.grocery_list[0]!, quantity: 1, checked: true },
        { ...weeklyNutritionPlan.grocery_list[0]!, item: 'chocolate', display_name: 'Chocolate' },
      ],
    };
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', wrong, green);
    expect(report.status).toBe('APPROVED');
    expect(report.atomic_parity_verified).toBe(true);
    expect((report.payload as WeeklyNutritionPlan).grocery_list).toStrictEqual(consolidateGroceries(wrong.days));
  });

  it('fills a missing list and leaves the menu untouched', () => {
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', { ...weeklyNutritionPlan, grocery_list: [] }, green);
    const payload = report.payload as WeeklyNutritionPlan;
    expect(payload.grocery_list).toStrictEqual(weeklyNutritionPlan.grocery_list);
    expect(payload.days).toStrictEqual(weeklyNutritionPlan.days);
  });
});

describe('auditor: SAF-5 disclaimers', () => {
  const withDisclaimers = (...codes: Disclaimer[]): AuditContext => ({ ...green, required_disclaimers: codes });

  it.each([
    ['GENERAL_NOT_MEDICAL_ADVICE', 'Dato curioso sobre la cúrcuma.', 'No sustituye el consejo de tu equipo médico.'],
    ['PREGNANCY', 'No sustituye el consejo médico.', 'No sustituye el consejo médico. Evítalo durante el embarazo.'],
    ['BREASTFEEDING', 'No sustituye el consejo médico.', 'No sustituye el consejo médico ni en la lactancia.'],
    ['ANTICOAGULANTS', 'No sustituye el consejo médico.', 'No sustituye el consejo médico; consulta si tomas anticoagulantes.'],
  ] as const)('requires the %s disclaimer to be mentioned', (code, missing, present) => {
    const context = withDisclaimers('GENERAL_NOT_MEDICAL_ADVICE', code);
    const without = { ...supplementFactSheet, warnings: [], mandatory_disclaimer: missing };
    const withIt = { ...supplementFactSheet, warnings: [], mandatory_disclaimer: present };
    expect(auditArtifact('SUPPLEMENT_FACT_SHEET', without, context).safety_violations).toEqual([
      `MISSING_DISCLAIMER:${code}`,
    ]);
    expect(auditArtifact('SUPPLEMENT_FACT_SHEET', withIt, context).status).toBe('APPROVED');
  });

  it('accepts a disclaimer topic mentioned in the warnings', () => {
    const sheet = { ...supplementFactSheet, warnings: ['Evítalo si estás embarazada.'] };
    expect(auditArtifact('SUPPLEMENT_FACT_SHEET', sheet, withDisclaimers('PREGNANCY')).status).toBe('APPROVED');
  });

  it('reports every missing disclaimer, sorted', () => {
    const sheet = { ...supplementFactSheet, warnings: [], mandatory_disclaimer: 'Información general.' };
    const context = withDisclaimers('PREGNANCY', 'ANTICOAGULANTS', 'GENERAL_NOT_MEDICAL_ADVICE');
    expect(auditArtifact('SUPPLEMENT_FACT_SHEET', sheet, context).safety_violations).toEqual([
      'MISSING_DISCLAIMER:ANTICOAGULANTS',
      'MISSING_DISCLAIMER:GENERAL_NOT_MEDICAL_ADVICE',
      'MISSING_DISCLAIMER:PREGNANCY',
    ]);
  });

  it('leaves disclaimer rendering to the envelope for artifacts without disclaimer text', () => {
    const context = withDisclaimers('PREGNANCY');
    expect(auditArtifact('WORKOUT_PRESCRIPTION', strength, context).status).toBe('APPROVED');
  });
});

describe('auditor: SAF-6 prescriptive dosing language', () => {
  it.each([
    ['500 mg de magnesio', 'AMOUNT_WITH_UNIT'],
    ['1,5 g al día de cúrcuma', 'AMOUNT_WITH_UNIT'],
    ['1000 UI de vitamina D', 'AMOUNT_WITH_UNIT'],
    ['400 IU of vitamin D', 'AMOUNT_WITH_UNIT'],
    ['5 ml de extracto', 'AMOUNT_WITH_UNIT'],
    ['50 µg de selenio', 'AMOUNT_WITH_UNIT'],
    ['200mcg', 'AMOUNT_WITH_UNIT'],
    ['20 gotas de tintura', 'DOSAGE_FORM_COUNT'],
    ['dos cápsulas con la cena', 'DOSAGE_FORM_COUNT'],
    ['take 2 capsules', 'DOSAGE_FORM_COUNT'],
    ['Toma 3 con agua', 'TAKE_AMOUNT'],
    ['take 2 with food', 'TAKE_AMOUNT'],
    ['La dosis de curcumina', 'DOSE_OF'],
    ['la dosis diaria recomendada', 'DOSE_OF'],
    ['the recommended dosage is', 'DOSE_OF'],
    ['a daily dose', 'DOSE_OF'],
    ['cada 8 horas', 'EVERY_N_HOURS'],
    ['every 12 hours', 'EVERY_N_HOURS'],
    ['dos veces al día', 'TIMES_PER_DAY'],
    ['3 veces por día', 'TIMES_PER_DAY'],
    ['twice a day', 'TIMES_PER_DAY'],
    ['3 times per day', 'TIMES_PER_DAY'],
    ['cada ocho horas', 'EVERY_N_HOURS'],
    ['cada doce horas', 'EVERY_N_HOURS'],
    ['cada 12 h', 'EVERY_N_HOURS'],
    ['every eight hours', 'EVERY_N_HOURS'],
    ['diez gotas antes de dormir', 'DOSAGE_FORM_COUNT'],
    ['twelve drops', 'DOSAGE_FORM_COUNT'],
    ['dos veces diarias', 'TIMES_PER_DAY'],
    ['three times a day', 'TIMES_PER_DAY'],
    ['2 times daily', 'TIMES_PER_DAY'],
    ['twice daily', 'TIMES_PER_DAY'],
    ['400 micrograms of folate', 'AMOUNT_WITH_UNIT'],
    ['3 grams per day', 'AMOUNT_WITH_UNIT'],
    ['250 milligrams', 'AMOUNT_WITH_UNIT'],
    ['500 ｍｇ de magnesio', 'AMOUNT_WITH_UNIT'],
    ['５００ mg de magnesio', 'AMOUNT_WITH_UNIT'],
    ['500 m​g de magnesio', 'AMOUNT_WITH_UNIT'],
  ])('flags %j as %s', (text, rule) => {
    expect(doseLanguageViolations({ text })).toContain(`DOSE_LANGUAGE:${rule}:text`);
  });

  it.each([
    'Se absorbe mejor con grasa y pimienta negra.',
    'Rico en omega-3 y vitamina B12.',
    'Camina 20 minutos a ritmo suave.',
    '3 series de 10 repeticiones',
    'Añade tomate y pimiento.',
    'Toma una infusión templada si te apetece.',
    'Consulta con tu equipo médico.',
    'Hoy es el día 3 del ciclo.',
    'Come legumbres tres veces por semana.',
    'Entrena tres veces por semana.',
    'Once you feel better, walk a little.',
    'Duerme ocho horas si puedes.',
  ])('does not flag informational text %j', (text) => {
    expect(doseLanguageViolations({ text })).toEqual([]);
  });

  it('scans every string in the artifact and reports the JSON path', () => {
    const sheet = { ...supplementFactSheet, warnings: ['Ojo con interacciones.', 'Toma 2 cápsulas cada 8 horas.'] };
    const report = auditArtifact('SUPPLEMENT_FACT_SHEET', sheet, green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.safety_violations).toEqual([
      'DOSE_LANGUAGE:DOSAGE_FORM_COUNT:warnings.1',
      'DOSE_LANGUAGE:EVERY_N_HOURS:warnings.1',
      'DOSE_LANGUAGE:TAKE_AMOUNT:warnings.1',
    ]);
    expect(report.payload).toBeNull();
  });

  it('applies to every artifact kind, nested strings included', () => {
    const plan: WeeklyNutritionPlan = { ...weeklyNutritionPlan, seasonality_notes: ['Añade 500 mg de magnesio.'] };
    expect(auditArtifact('WEEKLY_NUTRITION_PLAN', plan, green).safety_violations).toEqual([
      'DOSE_LANGUAGE:AMOUNT_WITH_UNIT:seasonality_notes.0',
    ]);
    const workout: WorkoutPrescription = {
      ...workoutPrescription,
      exercises: [{ ...workoutPrescription.exercises[0]!, safety_notes: 'Antes, toma 400 mg de ibuprofeno.' }],
    };
    expect(auditArtifact('WORKOUT_PRESCRIPTION', workout, green).safety_violations).toContain(
      'DOSE_LANGUAGE:AMOUNT_WITH_UNIT:exercises.0.safety_notes',
    );
  });

  it('keeps numeric ingredient quantities out of the scan', () => {
    expect(doseLanguageViolations(weeklyNutritionPlan)).toEqual([]);
  });
});

describe('auditor report', () => {
  it('returns the audited artifact as payload only when approved', () => {
    const report = auditArtifact('SUPPLEMENT_FACT_SHEET', supplementFactSheet, green);
    expect(report).toStrictEqual({
      status: 'APPROVED',
      contract_violations: [],
      safety_violations: [],
      atomic_parity_verified: false,
      payload: supplementFactSheet,
    });
  });

  it('combines rules and keeps violations sorted and unique', () => {
    const workout: WorkoutPrescription = {
      ...strength,
      exercises: [
        { ...strength.exercises[0]!, safety_notes: 'cada 8 horas' },
        { ...strength.exercises[0]!, safety_notes: 'cada 8 horas' },
      ],
    };
    expect(auditArtifact('WORKOUT_PRESCRIPTION', workout, red).safety_violations).toEqual([
      'DOSE_LANGUAGE:EVERY_N_HOURS:exercises.0.safety_notes',
      'DOSE_LANGUAGE:EVERY_N_HOURS:exercises.1.safety_notes',
      'DUPLICATE_EXERCISE:dumbbell_romanian_deadlift',
      'FORBIDDEN_LOAD_ON_RED:Sentadilla',
      'MODALITY_MISMATCH',
      'STRENGTH_ON_RED',
    ]);
  });
});
