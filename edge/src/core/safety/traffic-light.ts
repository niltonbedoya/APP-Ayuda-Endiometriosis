import type { CheckIn, TrafficLightStatus } from '../contracts/index.ts';
import { evaluateTriage } from './triage.ts';

/** rules-v1 §3: first match wins. Any triage emergency is RED. */
export function classifyTrafficLight(checkin: CheckIn): TrafficLightStatus {
  const emergency = evaluateTriage({ checkin }).status === 'EMERGENCY_REDIRECT';
  if (
    emergency ||
    checkin.pain_score >= 7 ||
    checkin.bleeding_level === 'HEAVY' ||
    checkin.bleeding_level === 'VERY_HEAVY' ||
    checkin.energy === 1
  ) {
    return 'RED';
  }
  if (checkin.pain_score >= 4 || checkin.energy <= 3 || checkin.bloating >= 2 || checkin.bleeding_level === 'MODERATE') {
    return 'YELLOW';
  }
  return 'GREEN';
}
