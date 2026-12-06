import { describe, expect, it } from 'vitest';
import { type AuditContext, auditArtifact } from '../../src/agents/index.ts';
import type { MenuDay, WeeklyNutritionPlan } from '../../src/core/contracts/index.ts';
import { consolidateGroceries } from '../../src/core/safety/index.ts';
import { weeklyNutritionPlan } from '../fixtures/contracts.ts';
import { breakfast, currentPlan, dinner, replacedPlan, replacementMeal, replaceTarget, withMeal } from '../fixtures/nutrition.ts';

const base: AuditContext = { traffic_light_status: 'GREEN' };
const replace: AuditContext = { ...base, replacement: { current_plan: currentPlan, target: replaceTarget } };

function audit(candidate: unknown, context: AuditContext = replace) {
  return auditArtifact('WEEKLY_NUTRITION_PLAN', candidate, context);
}

function withDay(plan: WeeklyNutritionPlan, position: number, day: MenuDay): WeeklyNutritionPlan {
  return { ...plan, days: plan.days.map((d, index) => (index === position ? day : d)) };
}

describe('auditor: menu consensus on NUTRITION_REPLACE (P5-S3, P5-S4)', () => {
  it('approves a candidate that changes only the target meal and recomputes the grocery list (WEL-3)', () => {
    const report = audit(replacedPlan);
    expect(report).toMatchObject({
      status: 'APPROVED',
      contract_violations: [],
      safety_violations: [],
      atomic_parity_verified: true,
    });
    const payload = report.payload as WeeklyNutritionPlan;
    expect(payload.days).toStrictEqual(replacedPlan.days);
    // Previous `checked` flags survive the recomputation, by item + unit.
    expect(payload.grocery_list).toStrictEqual(consolidateGroceries(replacedPlan.days, currentPlan.grocery_list));
    expect(payload.grocery_list.find((line) => line.item === 'calabaza')).toMatchObject({ checked: true, quantity: 300 });
    expect(payload.grocery_list.map((line) => line.item)).not.toContain('salmon');
    expect(payload.grocery_list.map((line) => line.item)).toContain('merluza');
  });

  it('rejects a candidate whose target meal is unchanged', () => {
    expect(audit({ ...currentPlan, grocery_list: [] })).toStrictEqual({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: ['MENU_CONSENSUS:days.0.meals.1.unchanged'],
      safety_violations: [],
      // Parity describes the recomputed list; the rejected payload is still withheld.
      atomic_parity_verified: true,
      payload: null,
    });
  });

  it('rejects a change to another meal of the target day', () => {
    const candidate = withMeal(replacedPlan, 0, 0, { ...breakfast, name: 'Tostadas con aguacate' });
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.0.meals.0']);
  });

  it('rejects a change on another day', () => {
    const candidate = withMeal(replacedPlan, 1, 0, replacementMeal);
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.1.meals.0']);
  });

  it.each([
    ['a missing day', { ...replacedPlan, days: replacedPlan.days.slice(0, 1) }],
    ['an extra day', { ...replacedPlan, days: [...replacedPlan.days, { day_index: 3, enabled: true, meals: [] }] }],
  ])('rejects %s', (_label, candidate) => {
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days']);
  });

  it('rejects a different meal count on a day', () => {
    const day = replacedPlan.days[1]!;
    const candidate = withDay(replacedPlan, 1, { ...day, meals: [...day.meals, replacementMeal] });
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.1.meals']);
  });

  it('rejects a dropped target meal', () => {
    const day = replacedPlan.days[0]!;
    const candidate = withDay(replacedPlan, 0, { ...day, meals: day.meals.slice(0, 1) });
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.0.meals']);
  });

  it.each([
    ['enabled', 1, { enabled: false }, 'MENU_CONSENSUS:days.1.enabled'],
    ['batch_cooking_flag changed', 0, { batch_cooking_flag: true }, 'MENU_CONSENSUS:days.0.batch_cooking_flag'],
    ['batch_cooking_flag added', 1, { batch_cooking_flag: false }, 'MENU_CONSENSUS:days.1.batch_cooking_flag'],
    ['day_index', 1, { day_index: 3 }, 'MENU_CONSENSUS:days.1.day_index'],
  ])('rejects a changed day field: %s', (_label, position, change, violation) => {
    const candidate = withDay(replacedPlan, position, { ...replacedPlan.days[position]!, ...change });
    expect(audit(candidate).contract_violations).toStrictEqual([violation]);
  });

  it('rejects reordered days', () => {
    const candidate = { ...replacedPlan, days: [...replacedPlan.days].reverse() };
    expect(audit(candidate).contract_violations).toStrictEqual([
      'MENU_CONSENSUS:days.0.batch_cooking_flag',
      'MENU_CONSENSUS:days.0.day_index',
      'MENU_CONSENSUS:days.0.meals',
      'MENU_CONSENSUS:days.1.batch_cooking_flag',
      'MENU_CONSENSUS:days.1.day_index',
      'MENU_CONSENSUS:days.1.meals',
    ]);
  });

  it('rejects a replacement that changes the slot of the meal it replaces (S9)', () => {
    const candidate = withMeal(currentPlan, 0, 1, { ...replacementMeal, slot: 'LUNCH' });
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.0.meals.1.slot']);
    const dropped = withMeal(currentPlan, 0, 1, { ...replacementMeal, slot: undefined });
    expect(audit(dropped).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.0.meals.1.slot']);
  });

  it('lets a replacement of a slotless stored meal stay slotless or take a slot (old plans)', () => {
    const { slot: _slot, ...old } = dinner;
    const oldPlan = withMeal(currentPlan, 0, 1, old);
    const context: AuditContext = { ...base, replacement: { current_plan: oldPlan, target: replaceTarget } };
    const { slot: _s2, ...slotless } = replacementMeal;
    expect(audit(withMeal(oldPlan, 0, 1, slotless), context).status).toBe('APPROVED');
    expect(audit(withMeal(oldPlan, 0, 1, replacementMeal), context).status).toBe('APPROVED');
  });

  it('locates the target by day_index, not by position', () => {
    const sparse: WeeklyNutritionPlan = {
      ...currentPlan,
      days: [{ ...currentPlan.days[0]!, day_index: 4 }, { ...currentPlan.days[1]!, day_index: 6 }],
    };
    const context: AuditContext = { ...base, replacement: { current_plan: sparse, target: { day_index: 6, meal_index: 0 } } };
    const lunchReplacement = { ...replacementMeal, slot: 'LUNCH' as const };
    expect(audit(withMeal(sparse, 1, 0, lunchReplacement), context).status).toBe('APPROVED');
    expect(audit(withMeal(sparse, 0, 0, replacementMeal), context).contract_violations).toStrictEqual([
      'MENU_CONSENSUS:days.0.meals.0',
      'MENU_CONSENSUS:days.1.meals.0.unchanged',
    ]);
  });

  it('compares meals structurally, whatever the key order', () => {
    const reordered = JSON.parse(
      JSON.stringify(replacedPlan, (_key, value: unknown) =>
        value !== null && typeof value === 'object' && !Array.isArray(value)
          ? Object.fromEntries(Object.entries(value).reverse())
          : value,
      ),
    ) as unknown;
    expect(audit(reordered).status).toBe('APPROVED');
  });

  it('treats a one-character change as a change', () => {
    const candidate = withMeal(replacedPlan, 1, 0, {
      ...replacedPlan.days[1]!.meals[0]!,
      ingredients: [{ ...replacedPlan.days[1]!.meals[0]!.ingredients[0]!, quantity: 301 }],
    });
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days.1.meals.0']);
  });

  it.each([
    ['changed', ['Las setas están en temporada en otoño.']],
    ['dropped', []],
    ['extended', [...currentPlan.seasonality_notes, 'Las setas están en temporada en otoño.']],
  ])('keeps the current seasonality_notes when the model returns them %s', (_label, notes) => {
    // The notes describe the accepted plan: the edge copies them instead of failing a valid replacement.
    expect(audit({ ...replacedPlan, seasonality_notes: notes })).toMatchObject({
      status: 'APPROVED',
      contract_violations: [],
      payload: { seasonality_notes: currentPlan.seasonality_notes },
    });
  });

  it('holds the copied seasonality_notes to the WEL-4 audit', () => {
    const dosingPlan = { ...currentPlan, seasonality_notes: ['Toma 500 mg de cúrcuma al día.'] };
    const report = audit(replacedPlan, { ...base, replacement: { current_plan: dosingPlan, target: replaceTarget } });
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.safety_violations).toContain('DOSE_LANGUAGE:AMOUNT_WITH_UNIT:seasonality_notes.0');
  });

  it('reports a changed day count', () => {
    const candidate = { ...replacedPlan, days: replacedPlan.days.slice(0, 1), seasonality_notes: [] };
    expect(audit(candidate).contract_violations).toStrictEqual(['MENU_CONSENSUS:days']);
  });

  it('still applies WEL-4 to the replacement meal', () => {
    const candidate = withMeal(currentPlan, 0, 1, { ...replacementMeal, microbiota_tags: ['Toma 2 cápsulas de omega-3'] });
    const report = audit(candidate);
    expect(report.status).toBe('REJECTED_WITH_RETRY');
    expect(report.contract_violations).toStrictEqual([]);
    expect(report.safety_violations).toStrictEqual([
      'DOSE_LANGUAGE:DOSAGE_FORM_COUNT:days.0.meals.1.microbiota_tags.0',
      'DOSE_LANGUAGE:TAKE_AMOUNT:days.0.meals.1.microbiota_tags.0',
      'SUPPLEMENT_TERM:days.0.meals.1.microbiota_tags.0',
    ]);
    expect(report.payload).toBeNull();
  });

  it('reports consensus and dose violations together', () => {
    const candidate = withMeal(currentPlan, 1, 0, { ...replacementMeal, name: 'Toma 2 cápsulas' });
    const report = audit(candidate);
    expect(report.contract_violations).toStrictEqual([
      'MENU_CONSENSUS:days.0.meals.1.unchanged',
      'MENU_CONSENSUS:days.1.meals.0',
    ]);
    expect(report.safety_violations.length).toBeGreaterThan(0);
  });

  it('checks the Zod contract before consensus', () => {
    const report = audit({ ...replacedPlan, days: [{ ...replacedPlan.days[0]!, day_index: 0 }] });
    expect(report.contract_violations).toStrictEqual(['days.0.day_index:too_small']);
  });
});

describe('auditor: NUTRITION_PLAN without a replacement (regression)', () => {
  it('approves any plan and recomputes the grocery list from scratch', () => {
    const report = audit({ ...weeklyNutritionPlan, grocery_list: [] }, base);
    expect(report).toStrictEqual({
      status: 'APPROVED',
      contract_violations: [],
      safety_violations: [],
      atomic_parity_verified: true,
      payload: { ...weeklyNutritionPlan, grocery_list: consolidateGroceries(weeklyNutritionPlan.days) },
    });
  });

  it('does not carry checked flags from an LLM-provided list', () => {
    const llm = { ...currentPlan };
    const report = audit(llm, base);
    expect((report.payload as WeeklyNutritionPlan).grocery_list.every((line) => !line.checked)).toBe(true);
  });
});

describe('auditor: menu consensus without a valid target', () => {
  it.each([
    ['a missing day', { day_index: 5, meal_index: 0 }],
    ['a missing meal', { day_index: 2, meal_index: 1 }],
  ])('rejects every candidate when the target names %s', (_label, target) => {
    const context: AuditContext = { ...base, replacement: { current_plan: currentPlan, target } };
    expect(audit(replacedPlan, context).contract_violations).toStrictEqual(['MENU_CONSENSUS:replace_target']);
  });
});
