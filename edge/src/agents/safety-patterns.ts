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

/**
 * Kitchen uses of `brote` (sprouts: `brotes de soja`, `ensalada de brotes`, `brotes tiernos`), which stay allowed;
 * any other `brote` reads as a flare.
 */
const SPROUTS_AFTER = String.raw`(?! (?:de (?:soja|alfalfa|bambu|brocoli|guisantes?|espinacas?|rabanitos?|rabanos?|lentejas?|judias?|mungo|girasol|cebolla|puerro|trigo|mostaza|remolacha|kale|col)|tiernos?|verdes?|frescos?)\b)`;
const SPROUTS_BEFORE = String.raw`(?<!(?:ensalada|mezcla|punado|tosta|salteado|wok|bol) (?:de |con )?)`;

/**
 * WEL-6: a disease or condition (`CONDITION_TERM:<path>`). The app names none; the glossary of
 * `openspec/changes/wellness-repositioning/spec-delta.md` lists the words, and its test proves each one is caught.
 */
export const CONDITION_TERMS: readonly RegExp[] = words(
  'endometriosis',
  'endo ?belly',
  'adenomiosis',
  'enfermedad(?:es)?',
  'patologi[ao]s?',
  'condicion(?:es)? asociad[ao]s?',
  'sindromes? de ovario poliquistico',
  'diseases?',
  'patholog(?:y|ies)',
);

/**
 * WEL-6: diagnostic or clinical language (`DIAGNOSTIC_TERM:<path>`): pain scales, bleeding, symptoms, flares, risk,
 * triage, prescriptions and therapeutic techniques. `molestia física`, `flujo menstrual`, `registro`, `día de descanso`
 * and `días de menor energía` are the words to use instead. `fitoterapia`, `dosis` and `fármaco` are WEL-4 terms.
 */
export const DIAGNOSTIC_TERMS: readonly RegExp[] = words(
  'dolor(?:es)?',
  'eva',
  'sangrados?',
  'sintomas?',
  'asintomatic[ao]s?',
  'crisis',
  String.raw`${SPROUTS_BEFORE}brotes?\b${SPROUTS_AFTER}`,
  'riesgos?',
  'triaje',
  'urgencias?',
  'senal(?:es)? de alarma',
  'prescripcion(?:es)?',
  'prescrit[ao]s?',
  'contraindicad[ao]s?',
  'contraindicacion(?:es)?',
  'suelo pelvico terapeutico',
  'descompresion(?:es)? lumbopelvicas?',
  'miofascial(?:es)?',
  'informes? medicos?',
  'ginecolog(?:[ao]s?|ias?)',
  'diagnostic(?:[ao]s?|ar|ad[ao]s?)',
  'diagnos(?:is|es|e|ed)',
  'symptoms?',
  'triage',
  'flare(?: ups?)?',
);
