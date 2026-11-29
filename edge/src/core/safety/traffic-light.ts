import type { CheckIn, TrafficLightStatus } from '../contracts/index.ts';

/** rules-v2 §3: the day status from the user's own entries; first match wins. */
export function classifyTrafficLight(checkin: CheckIn): TrafficLightStatus {
  if (
    checkin.discomfort >= 7 ||
    checkin.flow_level === 'HEAVY' ||
    checkin.flow_level === 'VERY_HEAVY' ||
    checkin.energy === 1
  ) {
    return 'RED';
  }
  if (checkin.discomfort >= 4 || checkin.energy <= 3 || checkin.bloating >= 2 || checkin.flow_level === 'MODERATE') {
    return 'YELLOW';
  }
  return 'GREEN';
}
