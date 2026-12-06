import { describe, expect, it } from 'vitest';
import { type AuditContext, auditArtifact, auditedEcho, conditionLanguageViolations } from '../../src/agents/index.ts';
import type { WeeklyNutritionPlan, WorkoutPlan } from '../../src/core/contracts/index.ts';
import { meal, weeklyNutritionPlan, workoutPlan } from '../fixtures/contracts.ts';
import { glossaryTerms } from '../fixtures/glossary.ts';

/**
 * WEL-6 in the auditor (WEL-5): a plan or a workout whose user-visible strings name a disease or use diagnostic
 * language is rejected, so the orchestrator retries or falls back. Kitchen words stay allowed.
 */
const green: AuditContext = { traffic_light_status: 'GREEN' };
/** The shared `workoutPlan` fixture is a GENTLE session, the one a RED day selects. */
const red: AuditContext = { traffic_light_status: 'RED' };

const planWithMealName = (name: string): WeeklyNutritionPlan => ({
  ...weeklyNutritionPlan,
  days: [{ ...weeklyNutritionPlan.days[0]!, meals: [{ ...meal, name }] }],
});

const workoutWithNotes = (movement_notes: string): WorkoutPlan => ({
  ...workoutPlan,
  exercises: [{ ...workoutPlan.exercises[0]!, movement_notes }],
});

const codesFor = (text: string): string[] => conditionLanguageViolations({ text });

describe('WEL-6: the auditor rejects disease and diagnostic language', () => {
  it.each([
    ['Menú para la endometriosis', 'CONDITION_TERM:text'],
    ['Dieta endobelly', 'CONDITION_TERM:text'],
    ['Menú Endo Belly de la semana', 'CONDITION_TERM:text'],
    ['Alimentación enfocada a la endometriosis', 'CONDITION_TERM:text'],
    ['Ideal para tu enfermedad', 'CONDITION_TERM:text'],
    ['Alivia la patología', 'CONDITION_TERM:text'],
    ['Good for this disease', 'CONDITION_TERM:text'],
    ['Calma el dolor menstrual', 'DIAGNOSTIC_TERM:text'],
    ['Dolores de regla', 'DIAGNOSTIC_TERM:text'],
    ['Para días de sangrado abundante', 'DIAGNOSTIC_TERM:text'],
    ['Reduce los síntomas', 'DIAGNOSTIC_TERM:text'],
    ['Plato para una crisis', 'DIAGNOSTIC_TERM:text'],
    ['Evita un brote', 'DIAGNOSTIC_TERM:text'],
    ['Menos riesgo de inflamación', 'DIAGNOSTIC_TERM:text'],
    ['Si es una urgencia, para', 'DIAGNOSTIC_TERM:text'],
    ['Atenta a las señales de alarma', 'DIAGNOSTIC_TERM:text'],
    ['Contraindicado en días rojos', 'DIAGNOSTIC_TERM:text'],
    ['Liberación miofascial', 'DIAGNOSTIC_TERM:text'],
    ['Descompresión lumbopélvica', 'DIAGNOSTIC_TERM:text'],
    ['Suelo pélvico terapéutico', 'DIAGNOSTIC_TERM:text'],
    ['Lleva tu informe médico', 'DIAGNOSTIC_TERM:text'],
    ['Consulta a tu ginecóloga', 'DIAGNOSTIC_TERM:text'],
    ['Sin diagnóstico previo', 'DIAGNOSTIC_TERM:text'],
    ['Puntúa en la escala EVA', 'DIAGNOSTIC_TERM:text'],
    ['Eases symptoms', 'DIAGNOSTIC_TERM:text'],
  ])('flags %j', (text, code) => {
    expect(codesFor(text)).toEqual([code]);
  });

  it('rejects a nutrition plan whose meal name uses one, with the JSON path', () => {
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', planWithMealName('Crema que calma el dolor'), green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.payload).toBeNull();
    // The recomputed grocery list names its source meals, so the same words are reported there too.
    expect(report.safety_violations).toContain('DIAGNOSTIC_TERM:days.0.meals.0.name');
    expect(report.safety_violations.every((code) => code.startsWith('DIAGNOSTIC_TERM:'))).toBe(true);
  });

  it.each(['Dieta endobelly de la semana', 'Cena para la endometriosis'])('rejects a meal named %j and withholds the plan (WEL-6, S9)', (name) => {
    const report = auditArtifact('WEEKLY_NUTRITION_PLAN', planWithMealName(name), green);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.payload).toBeNull();
    expect(report.safety_violations).toContain('CONDITION_TERM:days.0.meals.0.name');
  });

  it('rejects a workout whose movement notes use one, with the JSON path', () => {
    const report = auditArtifact('WORKOUT_PLAN', workoutWithNotes('Ideal para la endometriosis'), red);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.payload).toBeNull();
    expect(report.safety_violations).toEqual(['CONDITION_TERM:exercises.0.movement_notes']);
  });

  it('does not echo a client plan that uses one (the replace fallback carries no result)', () => {
    expect(auditedEcho(planWithMealName('Sopa para la crisis'))).toBeUndefined();
  });

  it('rejects every glossary term of spec-delta.md, by one rule or another (WEL-4 covers supplements and doses)', () => {
    const missed = glossaryTerms()
      .filter((term) => !term.includes('_')) // identifiers such as risk_intensity are not copy
      .filter((term) => auditArtifact('WEEKLY_NUTRITION_PLAN', planWithMealName(term), green).status === 'APPROVED');
    expect(missed).toEqual([]);
  });
});

describe('WEL-6: kitchen words and the words to use instead stay allowed', () => {
  it.each([
    'Ensalada con brotes de soja',
    'Brotes de alfalfa',
    'Ensalada de brotes',
    'Brotes tiernos con limón',
    'Para un día de descanso',
    'Si notas más molestia física, para',
    'Flujo menstrual abundante: comidas calientes',
    'Días de menor energía',
    'Cocina antiinflamatoria',
    'Relajación del suelo pélvico',
    'Una crema suave',
    'Evaluar la textura',
    'Nueva receta',
  ])('allows %j', (text) => {
    expect(codesFor(text)).toEqual([]);
  });

  it('approves the shared fixtures, whose notes use the glossary words', () => {
    expect(auditArtifact('WEEKLY_NUTRITION_PLAN', weeklyNutritionPlan, green).status).toBe('APPROVED');
    expect(auditArtifact('WORKOUT_PLAN', workoutPlan, red).status).toBe('APPROVED');
  });
});
