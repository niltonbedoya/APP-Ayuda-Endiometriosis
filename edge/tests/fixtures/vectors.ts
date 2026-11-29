import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import type {
  GroceryItem,
  Ingredient,
  LoadTag,
  Modality,
  TrafficLightStatus,
} from '../../src/core/contracts/index.ts';

/** Golden vectors shared with the Kotlin domain; they are the source of truth and are never edited here. */
const VECTORS_DIR = resolve(import.meta.dirname, '../../../shared/contracts/vectors');

interface VectorFile {
  readonly rules_version: string;
}

function loadVectors<T extends VectorFile>(file: string, version = '2'): T {
  const vectors = JSON.parse(readFileSync(join(VECTORS_DIR, file), 'utf8')) as T;
  if (vectors.rules_version !== version) {
    throw new Error(`${file}: unsupported rules_version ${vectors.rules_version}`);
  }
  return vectors;
}

export interface TrafficLightCase {
  readonly name: string;
  readonly input: unknown;
  readonly expected: TrafficLightStatus;
}

export interface GroceryCase {
  readonly name: string;
  readonly input: {
    readonly days: ReadonlyArray<{
      readonly day_index: number;
      readonly enabled: boolean;
      readonly meals: ReadonlyArray<{ readonly name: string; readonly ingredients: readonly Ingredient[] }>;
    }>;
    readonly previous: readonly GroceryItem[];
  };
  readonly expected: readonly GroceryItem[];
}

export interface WorkoutViolationCase {
  readonly name: string;
  readonly status: TrafficLightStatus;
  readonly plan: {
    readonly modality: Modality;
    readonly exercises: ReadonlyArray<{ readonly name: string; readonly load_tags: readonly LoadTag[] }>;
  };
  readonly expected: readonly string[];
}


export const trafficLightCases = loadVectors<VectorFile & { cases: TrafficLightCase[] }>(
  'traffic_light.json',
).cases;

export const groceryCases = loadVectors<VectorFile & { cases: GroceryCase[] }>('grocery.json').cases;

const workoutVectors = loadVectors<
  VectorFile & {
    modality_cases: Array<{ status: TrafficLightStatus; expected: Modality }>;
    violation_cases: WorkoutViolationCase[];
  }
>('workout_gate.json');

export const modalityCases = workoutVectors.modality_cases;
export const workoutViolationCases = workoutVectors.violation_cases;

/** One exercise as a plan sends it; load_tags and video_ref are what the gate overwrites. */
export interface CatalogGateExercise {
  readonly exercise_id: string;
  readonly name: string;
  readonly sets?: number;
  readonly load_tags: readonly LoadTag[];
  readonly video_ref: string;
}

/** P6-S3 catalog gate vectors (`catalog_gate.json`), shared with the Kotlin domain. */
export interface CatalogGateCase {
  readonly name: string;
  readonly status: TrafficLightStatus;
  readonly plan: { readonly modality: Modality; readonly exercises: readonly CatalogGateExercise[] };
  readonly expected_violations: readonly string[];
  readonly expected_normalized: ReadonlyArray<Pick<CatalogGateExercise, 'exercise_id' | 'load_tags' | 'video_ref'>>;
}

export const catalogGateCases = loadVectors<VectorFile & { cases: CatalogGateCase[] }>('catalog_gate.json').cases;


export interface TextNormalizationCase {
  readonly name: string;
  readonly input: string;
  readonly expected: string;
}

const textVectors = loadVectors<
  VectorFile & { cases: TextNormalizationCase[]; invalid_ingredient_names: string[] }
>('text_normalization.json');
export const textNormalizationCases = textVectors.cases;
export const invalidIngredientNames = textVectors.invalid_ingredient_names;

/** M4 wellness contract vectors (`wellness_contracts.json`): one wire document per case, accepted or rejected. */
export interface WellnessContractCase {
  readonly name: string;
  readonly contract: 'CheckIn' | 'WellnessState' | 'WorkoutPlan';
  readonly document: unknown;
  readonly valid: boolean;
}

export const wellnessContractCases = loadVectors<VectorFile & { cases: WellnessContractCase[] }>(
  'wellness_contracts.json',
).cases;
