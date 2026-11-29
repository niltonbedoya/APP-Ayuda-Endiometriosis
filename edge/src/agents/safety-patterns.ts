/**
 * WEL-4 patterns. They run on `normalizeText(foldLookalikes(text))` output (compatibility forms folded, invisible
 * characters removed, micro signs read as `u`, lowercase ASCII, accents folded, punctuation as single spaces), so
 * `1,5 mg` arrives as `1 5 mg`, `µg` as `ug` and `N-acetilcisteína` as `n acetilcisteina`. Every term is matched as
 * whole words. Add a pattern here, with a test, to extend a rule.
 *
 * Real food stays allowed: grams, kilograms and millilitres are food quantities, `cúrcuma` alone is a spice, and
 * `antiinflamatoria` alone is the product's style of cooking. `hormonas` alone is cycle or labelling talk (`pollo sin
 * hormonas`), and kitchen uses of a dosage-form word (`café en cápsulas`, `una pastilla de caldo`) are not supplements. Weekly frequencies (`tres veces por semana`) are
 * ordinary meal and training advice.
 */
const NUMBER = String.raw`\d+(?: \d+)?`;
const NUMBER_WORD = String.raw`(?:\d+|una?|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|media|medio|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)`;
const DOSE_UNITS = String.raw`(?:mg|mcg|ug|miligramos?|microgramos?|milligrams?|micrograms?|ui|iu)`;
const DOSAGE_FORMS = String.raw`(?:capsulas?|comprimidos?|pastillas?|tabletas?|perlas?|gotas?|sobres?|capsules?|tablets?|pills?|drops?|softgels?)`;

/** Everyday kitchen uses of a dosage-form word (`una pastilla de caldo`, `dos gotas de limón`), which stay allowed. */
const FOOD_FORM = String.raw`(?! de (?:caldo|limon|levadura|vainilla|aceite|gelatina|tabasco|cafe|te|infusion|chocolate|azafran)\b)`;

const words = (...terms: readonly string[]): RegExp[] => terms.map((term) => new RegExp(String.raw`\b${term}\b`));

/** WEL-4: supplements and their dosage forms (`SUPPLEMENT_TERM:<path>`). */
export const SUPPLEMENT_TERMS: readonly RegExp[] = words(
  'suplement(?:os?|acion(?:es)?)',
  'complementos? alimentici[oa]s?',
  'complementos? alimentarios?',
  String.raw`(?<!cafe en )capsulas?\b${FOOD_FORM}`,
  String.raw`(?<!(?:zumo|jugo) )comprimidos?`,
  String.raw`pastillas?\b${FOOD_FORM}`,
  'nac',
  'n acetilcisteina',
  'magnesio',
  'bisglicinato',
  'citrato de magnesio',
  'curcuma en capsulas?',
  String.raw`extracto de (?!(?:vainilla|levadura|almendra|cafe|malta)\b)`,
  'extractos? (?:secos?|estandarizados?)',
  'melatonina',
  'creatina',
  'perlas? de omega 3',
  'fitoterapia',
  'probioticos? en capsulas?',
  'vitaminas? en suplementos?',
  'omega 3 en (?:capsulas?|perlas?)',
);

/** WEL-4: drugs (`DRUG_TERM:<path>`). `antiinflamatorio` alone is not one; only the non-steroidal drug class is. */
export const DRUG_TERMS: readonly RegExp[] = words(
  'farmacos?',
  'medicamentos?',
  'medicacion',
  'ibuprofeno',
  'paracetamol',
  'naproxeno',
  'aines?',
  'analgesicos?',
  'anticonceptiv[oa]s?',
  'pildoras?',
  'anticoagulantes?',
  'terapias? hormonal(?:es)?',
  'tratamientos? hormonal(?:es)?',
  'hormonas? sinteticas?',
  'hormonas? (?:en|de) (?:pastillas?|comprimidos?|capsulas?)',
  'progestagenos?',
  'antiinflamatorios? no esteroideos?',
);

/** WEL-4: dosing language, Spanish and English (`DOSE_LANGUAGE:<rule>:<path>`). Informational text must not match. */
export const DOSE_PATTERNS: ReadonlyArray<readonly [id: string, pattern: RegExp]> = [
  ['AMOUNT_WITH_UNIT', new RegExp(String.raw`\b${NUMBER} ?${DOSE_UNITS}\b`)],
  ['DOSAGE_FORM_COUNT', new RegExp(String.raw`\b${NUMBER_WORD} ${DOSAGE_FORMS}\b${FOOD_FORM}`)],
  ['TAKE_AMOUNT', /\b(?:toma|tome|tomar|tomate|ingiere|ingerir|take|takes|taking)\s\d+\b/],
  ['DOSE_OF', /\b(?:dosis|(?:daily|recommended|maximum) dos(?:e|age)|dos(?:e|age) of)\b/],
  ['EVERY_N_HOURS', new RegExp(String.raw`\b(?:cada|every) ${NUMBER_WORD} (?:horas?|hours?|h)\b`)],
  [
    'TIMES_PER_DAY',
    new RegExp(
      String.raw`\b(?:${NUMBER_WORD} (?:veces|vez) (?:(?:al|por|a) dia|diarias?)|(?:once|twice|thrice|${NUMBER_WORD} times) (?:(?:a|per) day|daily))\b`,
    ),
  ],
];
