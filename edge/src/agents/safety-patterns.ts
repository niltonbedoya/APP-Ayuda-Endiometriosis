import type { Disclaimer } from '../core/contracts/index.ts';

/**
 * Patterns run on `normalizeText(foldLookalikes(text))` output (compatibility forms folded, invisible
 * characters removed, lowercase ASCII, accents folded, punctuation as single spaces), so `1,5 mg` arrives
 * as `1 5 mg` and `µg` as ` g`. Add a pattern here, with a test, to extend a rule. Weekly frequencies
 * (`tres veces por semana`) are deliberately not dosing: they are ordinary meal and training advice.
 */
const NUMBER = String.raw`\d+(?: \d+)?`;
const NUMBER_WORD = String.raw`(?:\d+|una?|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|media|medio|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)`;
const DOSE_UNITS = String.raw`(?:mg|mcg|ug|g|gr|gramos?|miligramos?|microgramos?|grams?|milligrams?|micrograms?|ml|mililitros?|millilit(?:er|re)s?|ui|iu)`;
const DOSAGE_FORMS = String.raw`(?:capsulas?|comprimidos?|pastillas?|tabletas?|perlas?|gotas?|sobres?|capsules?|tablets?|pills?|drops?|softgels?)`;

/** SAF-6: prescriptive dosing language (Spanish and English). Informational text must not match. */
export const DOSE_PATTERNS: ReadonlyArray<readonly [id: string, pattern: RegExp]> = [
  ['AMOUNT_WITH_UNIT', new RegExp(String.raw`\b${NUMBER} ?${DOSE_UNITS}\b`)],
  ['DOSAGE_FORM_COUNT', new RegExp(String.raw`\b${NUMBER_WORD} ${DOSAGE_FORMS}\b`)],
  ['TAKE_AMOUNT', /\b(?:toma|tome|tomar|tomate|ingiere|ingerir|take|takes|taking)\s\d+\b/],
  ['DOSE_OF', /\b(?:dosis (?:de|diaria|recomendada|maxima|minima)|(?:daily|recommended|maximum) dos(?:e|age)|dos(?:e|age) of)\b/],
  ['EVERY_N_HOURS', new RegExp(String.raw`\b(?:cada|every) ${NUMBER_WORD} (?:horas?|hours?|h)\b`)],
  [
    'TIMES_PER_DAY',
    new RegExp(
      String.raw`\b(?:${NUMBER_WORD} (?:veces|vez) (?:(?:al|por|a) dia|diarias?)|(?:once|twice|thrice|${NUMBER_WORD} times) (?:(?:a|per) day|daily))\b`,
    ),
  ],
];

/**
 * SAF-5: a supplement fact sheet's disclaimer (or warnings) must mention every required topic. Terms are
 * normalized stems matched at a word start.
 */
export const DISCLAIMER_TERMS: Readonly<Record<Disclaimer, readonly RegExp[]>> = {
  GENERAL_NOT_MEDICAL_ADVICE: [
    /\bno sustituye\b/,
    /\bconsejo medico\b/,
    /\bequipo medico\b/,
    /\bconsult/,
    /\bprofesional (?:sanitario|de la salud)\b/,
    /\bmedical advice\b/,
    /\bhealthcare professional\b/,
  ],
  PREGNANCY: [/\bembaraz/, /\bgestacion/, /\bpregnan/],
  BREASTFEEDING: [/\blactancia\b/, /\blactante/, /\bamamant/, /\bbreastfeed/],
  ANTICOAGULANTS: [/\banticoagula/, /\bantiagregante/, /\bblood thinner/],
};
