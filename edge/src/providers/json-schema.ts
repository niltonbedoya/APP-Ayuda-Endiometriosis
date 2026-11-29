import { type ZodType, z } from 'zod';

export type JsonSchema = Record<string, unknown>;

const SCHEMA_NAME = /^[A-Za-z0-9_-]{1,64}$/;

/** Throws before any request when a schema name would be rejected by a provider (tool / schema names). */
export function assertSchemaName(name: string): void {
  if (!SCHEMA_NAME.test(name)) throw new TypeError(`schemaName must match ${SCHEMA_NAME.source}`);
}

/**
 * The JSON Schema sent to providers to guide decoding. It describes the output (`io: 'output'`) and drops
 * `$schema`, which some providers reject. It is guidance only: Zod parsing remains the authority.
 */
export function toProviderJsonSchema(schema: ZodType): JsonSchema {
  const { $schema: _dialect, ...body } = z.toJSONSchema(schema, {
    target: 'draft-2020-12',
    io: 'output',
    unrepresentable: 'any',
  }) as JsonSchema;
  return body;
}

function isRecord(value: unknown): value is JsonSchema {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * OpenAI strict structured outputs require every object to list all its properties as required and to
 * forbid additional ones. Schemas with optional properties are sent with `strict: false` instead.
 */
export function isStrictCompatible(node: unknown): boolean {
  if (Array.isArray(node)) return node.every(isStrictCompatible);
  if (!isRecord(node)) return true;
  if (isRecord(node.properties)) {
    const keys = Object.keys(node.properties);
    const required = Array.isArray(node.required) ? node.required : [];
    if (node.additionalProperties !== false || !keys.every((key) => required.includes(key))) return false;
  }
  return Object.values(node).every(isStrictCompatible);
}

/**
 * Constraint keywords that Anthropic structured outputs reject and that make Gemini serving refuse a large schema
 * ("too many states"). Zod still enforces every one of them when parsing the output.
 */
const CONSTRAINT_KEYWORDS = new Set([
  'minimum',
  'maximum',
  'exclusiveMinimum',
  'exclusiveMaximum',
  'multipleOf',
  'minLength',
  'maxLength',
  'pattern',
  'minItems',
  'maxItems',
  'uniqueItems',
]);

function withoutConstraints(node: unknown, closeObjects: boolean): unknown {
  if (Array.isArray(node)) return node.map((item) => withoutConstraints(item, closeObjects));
  if (!isRecord(node)) return node;
  const out: JsonSchema = {};
  for (const [key, value] of Object.entries(node)) {
    if (CONSTRAINT_KEYWORDS.has(key)) continue;
    // `properties` maps names to schemas; never drop a property just because its name is a keyword.
    out[key] =
      key === 'properties' && isRecord(value)
        ? Object.fromEntries(
            Object.entries(value).map(([name, schema]) => [name, withoutConstraints(schema, closeObjects)]),
          )
        : withoutConstraints(value, closeObjects);
  }
  if (closeObjects && out.type === 'object') out.additionalProperties = false;
  return out;
}

/**
 * The provider schema adapted to Anthropic structured outputs: unsupported numeric, string and array
 * constraints are removed and every object is closed (`additionalProperties: false`, required there).
 */
export function toAnthropicJsonSchema(schema: ZodType): JsonSchema {
  return withoutConstraints(toProviderJsonSchema(schema), true) as JsonSchema;
}

/**
 * The provider schema adapted to Gemini `responseJsonSchema`: the same constraint keywords are removed, because the
 * full weekly-plan schema otherwise fails with "too many states for serving". Structure, enums and required fields
 * still guide decoding; the Zod parse and the auditor reject anything out of bounds (WEL-5).
 */
export function toGeminiJsonSchema(schema: ZodType): JsonSchema {
  return withoutConstraints(toProviderJsonSchema(schema), false) as JsonSchema;
}
