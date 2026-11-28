import type { CheckIn, TrafficLightStatus } from '../contracts/index.ts';

/** rules-v1 §3: the day status from the user's own entries; first match wins. */
export function classifyTrafficLight(checkin: CheckIn): TrafficLightStatus {
  if (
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
