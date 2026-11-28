import type {
  CheckIn,
  Disclaimer,
  EmergencyReason,
  SafetyEvaluation,
  Symptom,
  TriageInput,
  WarningReason,
} from '../contracts/index.ts';
import { sortedUnique, tokenize } from './text.ts';

const SYMPTOM_REASONS: Readonly<Record<Symptom, EmergencyReason>> = {
  FEVER: 'FEVER',
  PERITONEAL_SIGNS: 'PERITONEAL_SIGNS',
  SYNCOPE: 'SYNCOPE',
};

/** rules-v1 §2.1 message phrases, already normalized. A trailing `*` marks a stem on the last token. */
const MESSAGE_PHRASES: ReadonlyArray<readonly [EmergencyReason, readonly string[]]> = [
  ['SUDDEN_SEVERE_PAIN', ['dolor insoportable', 'dolor repentino', 'dolor subito']],
  ['ABNORMAL_HEAVY_BLEEDING', ['sangrado abundante', 'hemorragi*', 'empap*']],
  ['PERITONEAL_SIGNS', ['abdomen duro', 'vientre duro', 'abdomen rigido', 'tripa dura']],
  ['SYNCOPE', ['desmay*', 'perdi el conocimiento', 'perdi la consciencia']],
  ['FEVER', ['fiebre']],
];

const NEGATIONS: ReadonlySet<string> = new Set(['no', 'sin', 'nunca']);
const NEGATION_WINDOW = 3;

function tokenMatches(token: string | undefined, pattern: string, isLast: boolean): boolean {
  if (token === undefined) return false;
  return isLast && pattern.endsWith('*') ? token.startsWith(pattern.slice(0, -1)) : token === pattern;
}

function isNegated(tokens: readonly string[], start: number): boolean {
  return tokens.slice(Math.max(0, start - NEGATION_WINDOW), start).some((token) => NEGATIONS.has(token));
}

/**
 * True when at least one occurrence of the phrase, as a contiguous token sequence, is not negated by a
 * whole-token `no`/`sin`/`nunca` among the 3 previous tokens (rules-v1 §2.3).
 */
function containsPhrase(tokens: readonly string[], phrase: string): boolean {
  const patterns = phrase.split(' ');
  const last = patterns.length - 1;
  for (let start = 0; start + patterns.length <= tokens.length; start += 1) {
    const matches = patterns.every((pattern, offset) =>
      tokenMatches(tokens[start + offset], pattern, offset === last),
    );
    if (matches && !isNegated(tokens, start)) return true;
  }
  return false;
}

function emergencyReasons(checkin: CheckIn, message: string | undefined): EmergencyReason[] {
  const reasons: EmergencyReason[] = checkin.symptoms.map((symptom) => SYMPTOM_REASONS[symptom]);
  if (checkin.pain_score === 10 && checkin.pain_onset === 'SUDDEN') reasons.push('SUDDEN_SEVERE_PAIN');
  if (checkin.bleeding_level === 'VERY_HEAVY') reasons.push('ABNORMAL_HEAVY_BLEEDING');
  if (message !== undefined) {
    const tokens = tokenize(message);
    for (const [reason, phrases] of MESSAGE_PHRASES) {
      if (phrases.some((phrase) => containsPhrase(tokens, phrase))) reasons.push(reason);
    }
  }
  return sortedUnique(reasons);
}

function warningReasons(checkin: CheckIn): WarningReason[] {
  const reasons: WarningReason[] = [];
  if (checkin.pain_score >= 8) reasons.push('SEVERE_PAIN');
  if (checkin.bleeding_level === 'HEAVY') reasons.push('HEAVY_BLEEDING');
  return sortedUnique(reasons);
}

function requiredDisclaimers(profile: TriageInput['profile']): Disclaimer[] {
  const disclaimers: Disclaimer[] = ['GENERAL_NOT_MEDICAL_ADVICE'];
  if (profile?.pregnant) disclaimers.push('PREGNANCY');
  if (profile?.breastfeeding) disclaimers.push('BREASTFEEDING');
  if (profile?.anticoagulants) disclaimers.push('ANTICOAGULANTS');
  return sortedUnique(disclaimers);
}

/**
 * Deterministic red-flag triage (SAF-1, rules-v1 §2). Runs before any LLM call; the apps run the same
 * rules on device (SAF-2) and the edge repeats them as a second line of defense.
 */
export function evaluateTriage(input: TriageInput): SafetyEvaluation {
  const emergencies = emergencyReasons(input.checkin, input.message);
  const required_disclaimers = requiredDisclaimers(input.profile);
  if (emergencies.length > 0) {
    return {
      status: 'EMERGENCY_REDIRECT',
      alert_level: 'CRITICAL',
      emergency_reasons: emergencies,
      warning_reasons: [],
      required_disclaimers,
    };
  }
  const warnings = warningReasons(input.checkin);
  return {
    status: 'SAFE',
    alert_level: warnings.length > 0 ? 'WARNING' : 'INFO',
    emergency_reasons: [],
    warning_reasons: warnings,
    required_disclaimers,
  };
}
