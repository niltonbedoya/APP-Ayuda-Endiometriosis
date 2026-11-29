import { z } from 'zod';

export const CyclePhaseSchema = z.enum(['MENSTRUAL', 'FOLLICULAR', 'OVULATORY', 'LUTEAL']);
export type CyclePhase = z.infer<typeof CyclePhaseSchema>;

export const TrafficLightStatusSchema = z.enum(['RED', 'YELLOW', 'GREEN']);
export type TrafficLightStatus = z.infer<typeof TrafficLightStatusSchema>;

export const IntensitySchema = z.enum(['LOW', 'MEDIUM', 'HIGH']);
export type Intensity = z.infer<typeof IntensitySchema>;

/** Projected window of lower-energy days, as day offsets from today (cycle-engine-v1 §7); `end_day >= start_day`. */
export const LowEnergyWindowSchema = z
  .strictObject({
    start_day: z.int().min(1),
    end_day: z.int().min(1),
    intensity: IntensitySchema,
  })
  .refine((window) => window.end_day >= window.start_day, {
    message: 'end_day must not be before start_day',
    path: ['end_day'],
  });
export type LowEnergyWindow = z.infer<typeof LowEnergyWindowSchema>;

/** Output of the `analizador` (the on-device `CycleEngine`): the day as the user's own records describe it. */
export const WellnessStateSchema = z.strictObject({
  current_phase: CyclePhaseSchema,
  traffic_light_status: TrafficLightStatusSchema,
  cycle_day: z.int().min(1),
  estimate_confidence: z.number().min(0).max(1),
  projected_low_energy_window: LowEnergyWindowSchema,
});
export type WellnessState = z.infer<typeof WellnessStateSchema>;
