import { describe, expect, it } from 'vitest';
import { type AuditContext, auditArtifact, planDayCount } from '../../src/agents/index.ts';
import type { AgentRequest, MenuDay, WeeklyNutritionPlan } from '../../src/core/contracts/index.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { planOfDays, weekPlan } from '../fixtures/nutrition.ts';

const base: AuditContext = { traffic_light_status: 'GREEN' };

function audit(candidate: WeeklyNutritionPlan, day_count: number) {
  return auditArtifact('WEEKLY_NUTRITION_PLAN', { ...candidate, grocery_list: [] }, { ...base, day_count });
}

function withDays(plan: WeeklyNutritionPlan, change: (day: MenuDay, position: number) => MenuDay): WeeklyNutritionPlan {
  return { ...plan, days: plan.days.map(change) };
}

describe('planner day count (P5-S1)', () => {
  it.each<[string, Partial<AgentRequest>, number]>([
    ['7 without projected phases', {}, 7],
    ['the projected phase count', { projected_phases: ['LUTEAL', 'MENSTRUAL', 'MENSTRUAL'] }, 3],
  ])('is %s', (_label, options, expected) => {
    const request: AgentRequest = { type: 'NUTRITION_PLAN', checkin: checkIn, ...options };
    expect(planDayCount(request)).toBe(expected);
  });
});

describe('auditor: NUTRITION_PLAN structure (P5-S1)', () => {
  it.each([7, 3, 1])('approves a well-formed %i-day plan for that day count', (n) => {
    const report = audit(planOfDays(n), n);
    expect(report).toMatchObject({ status: 'APPROVED', contract_violations: [], safety_violations: [] });
  });

  it('accepts day_index 1..n in any order, each once', () => {
    const shuffled = { ...weekPlan, days: [...weekPlan.days].reverse() };
    expect(audit(shuffled, 7).status).toBe('APPROVED');
  });

  it.each([
    ['fewer days than requested', planOfDays(1), 7],
    ['no days at all', planOfDays(0), 7],
  ])('rejects %s as a contract violation', (_label, plan, n) => {
    expect(audit(plan, n)).toStrictEqual({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: ['PLAN_STRUCTURE:days'],
      safety_violations: [],
      atomic_parity_verified: true,
      payload: null,
    });
  });

  it('rejects more days than requested, flagging every day_index past the day count', () => {
    expect(audit(planOfDays(5), 3)).toMatchObject({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: ['PLAN_STRUCTURE:days', 'PLAN_STRUCTURE:days.3.day_index', 'PLAN_STRUCTURE:days.4.day_index'],
      payload: null,
    });
  });

  it('rejects a repeated day_index at the repeating position', () => {
    const repeated = withDays(planOfDays(3), (day, i) => (i === 2 ? { ...day, day_index: 1 } : day));
    expect(audit(repeated, 3)).toMatchObject({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: ['PLAN_STRUCTURE:days.2.day_index'],
      payload: null,
    });
  });

  it('rejects a day_index outside 1..n', () => {
    const outside = withDays(planOfDays(3), (day, i) => (i === 1 ? { ...day, day_index: 5 } : day));
    expect(audit(outside, 3).contract_violations).toStrictEqual(['PLAN_STRUCTURE:days.1.day_index']);
  });

  it('rejects a day with zero meals', () => {
    const empty = withDays(weekPlan, (day, i) => (i === 4 ? { ...day, meals: [] } : day));
    expect(audit(empty, 7)).toMatchObject({
      status: 'REJECTED_WITH_RETRY',
      contract_violations: ['PLAN_STRUCTURE:days.4.meals'],
      payload: null,
    });
  });

  it('reports every structure violation together', () => {
    const broken = withDays(planOfDays(2), (day, i) => (i === 1 ? { ...day, day_index: 1, meals: [] } : day));
    expect(audit(broken, 3).contract_violations).toStrictEqual([
      'PLAN_STRUCTURE:days',
      'PLAN_STRUCTURE:days.1.day_index',
      'PLAN_STRUCTURE:days.1.meals',
    ]);
  });

  it('checks the Zod contract before the structure', () => {
    const report = audit(withDays(planOfDays(1), (day) => ({ ...day, day_index: 0 })), 7);
    expect(report.contract_violations).toStrictEqual(['days.0.day_index:too_small']);
  });
});

describe('auditor: NUTRITION_PLAN meals, slots and variety (S9)', () => {
  const smallFish = /sardina|boquer|caballa|arenque|anchoa/i;
  const nutOrSeed = /nuez|nueces|almendra|avellana|semillas de (lino|ch)/i;

  it('the well-formed week has 7 days of three slotted meals, small fish three times and nuts at least three times', () => {
    const meals = weekPlan.days.flatMap((day) => day.meals);
    for (const day of weekPlan.days) expect(day.meals.map((meal) => meal.slot)).toStrictEqual(['BREAKFAST', 'LUNCH', 'DINNER']);
    expect(meals.filter((meal) => meal.ingredients.some((i) => smallFish.test(i.name)))).toHaveLength(3);
    expect(meals.filter((meal) => meal.ingredients.some((i) => nutOrSeed.test(i.name))).length).toBeGreaterThanOrEqual(3);
    expect(new Set(meals.map((meal) => meal.name)).size).toBe(21);
    // Canned, cured or smoked fish is HIGH histamine: the tags stay honest.
    for (const meal of meals.filter((m) => m.ingredients.some((i) => smallFish.test(i.name)))) {
      expect(meal.digestive_tags.histamine).toBe('HIGH');
    }
  });

  it('rejects an enabled day with fewer than three meals', () => {
    const plan = withDays(weekPlan, (day, i) => (i === 3 ? { ...day, meals: day.meals.slice(0, 2) } : day));
    expect(audit(plan, 7).contract_violations).toStrictEqual(['PLAN_STRUCTURE:days.3.slots']);
  });

  it('rejects an enabled day with more than three meals', () => {
    const plan = withDays(weekPlan, (day, i) => (i === 0 ? { ...day, meals: [...day.meals, { ...day.meals[0]!, name: 'Merienda de fruta' }] } : day));
    expect(audit(plan, 7).contract_violations).toStrictEqual(['PLAN_STRUCTURE:days.0.slots']);
  });

  it('rejects meals without a slot or out of order', () => {
    const swapped = withDays(weekPlan, (day, i) => (i === 1 ? { ...day, meals: [day.meals[1]!, day.meals[0]!, day.meals[2]!] } : day));
    expect(audit(swapped, 7).contract_violations).toStrictEqual(['PLAN_STRUCTURE:days.1.slots']);
    const slotless = withDays(weekPlan, (day, i) => (i === 2 ? { ...day, meals: day.meals.map(({ slot: _slot, ...rest }) => rest) } : day));
    expect(audit(slotless, 7).contract_violations).toStrictEqual(['PLAN_STRUCTURE:days.2.slots']);
  });

  it('does not ask a disabled day for meals in slots', () => {
    const plan = withDays(weekPlan, (day, i) => (i === 5 ? { ...day, enabled: false, meals: day.meals.slice(0, 1) } : day));
    expect(audit(plan, 7).status).toBe('APPROVED');
  });

  it('accepts a meal repeated on another day, as batch cooking does', () => {
    const plan = withDays(weekPlan, (day, i) =>
      i === 4 ? { ...day, meals: [{ ...day.meals[0]!, name: 'DESAYUNO DE TEMPORADA 1' }, ...day.meals.slice(1)] } : day,
    );
    expect(audit(plan, 7).status).toBe('APPROVED');
  });
});
