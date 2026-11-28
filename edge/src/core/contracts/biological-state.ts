import { z } from 'zod';

export const CyclePhaseSchema = z.enum(['MENSTRUAL', 'FOLLICULAR', 'OVULATORY', 'LUTEAL']);
export type CyclePhase = z.infer<typeof CyclePhaseSchema>;

export const TrafficLightStatusSchema = z.enum(['RED', 'YELLOW', 'GREEN']);
export type TrafficLightStatus = z.infer<typeof TrafficLightStatusSchema>;

export const RiskIntensitySchema = z.enum(['LOW', 'MEDIUM', 'HIGH']);
export type RiskIntensity = z.infer<typeof RiskIntensitySchema>;

/** Projected risk window; the meaning of the day numbers is pinned by the predictive engine (Phase 3). */
export const RiskWindowSchema = z
  .strictObject({
    start_day: z.int().min(1),
    end_day: z.int().min(1),
    risk_intensity: RiskIntensitySchema,
  })
  .refine((window) => window.end_day >= window.start_day, {
    message: 'end_day must not be before start_day',
    path: ['end_day'],
  });
export type RiskWindow = z.infer<typeof RiskWindowSchema>;

/** Output of the `analizador` agent. */
export const BiologicalStateSchema = z.strictObject({
  current_phase: CyclePhaseSchema,
  traffic_light_status: TrafficLightStatusSchema,
  cycle_day: z.int().min(1),
  confidence_score: z.number().min(0).max(1),
  projected_risk_window: RiskWindowSchema,
});
export type BiologicalState = z.infer<typeof BiologicalStateSchema>;
