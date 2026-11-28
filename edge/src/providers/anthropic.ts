import { ProviderError } from './errors.ts';
import { isRecord, parseJsonOutput, postJson, usageOf } from './http.ts';
import { assertSchemaName, toAnthropicJsonSchema } from './json-schema.ts';
import { structuredResult } from './result.ts';
import type { AdapterSettings, LlmProvider, StructuredRequest, StructuredResult, TierModels } from './types.ts';

export const ANTHROPIC_DEFAULT_MODELS: TierModels = { base: 'claude-haiku-5-5', pro: 'claude-sonnet-5-5' };

const ENDPOINT = 'https://api.anthropic.com/v1/messages';
const API_VERSION = '2026-10-21';
/** The Messages API requires `max_tokens`. */
const DEFAULT_MAX_TOKENS = 4096;
/** Thinking is on by default on the 5.5 models; low effort keeps short structured answers within budget. */
const EFFORT = 'low';

function outputText(body: unknown): string {
  if (!isRecord(body)) throw new ProviderError('anthropic', 'server_error');
  if (body.stop_reason === 'refusal') throw new ProviderError('anthropic', 'refused');
  // Output cut by max_tokens may be partial JSON.
  if (body.stop_reason === 'max_tokens') throw new ProviderError('anthropic', 'invalid_output');
  const blocks = Array.isArray(body.content) ? body.content : [];
  // Thinking blocks come first and are ignored; the JSON is the text blocks.
  const text = blocks
    .map((block) => (isRecord(block) && block.type === 'text' && typeof block.text === 'string' ? block.text : ''))
    .join('');
  if (text === '') throw new ProviderError('anthropic', 'invalid_output');
  return text;
}

/**
 * Anthropic Messages API with structured outputs (`output_config.format`, JSON Schema). Forced tool use
 * and sampling parameters are not sent: current models reject them with HTTP 400, so `temperature` is
 * ignored for this provider.
 */
export function createAnthropicProvider(settings: AdapterSettings): LlmProvider {
  return {
    id: 'anthropic',
    async generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
      assertSchemaName(request.schemaName);
      const model = settings.models[request.tier];
      const body = await postJson({
        fetch: settings.fetch,
        provider: 'anthropic',
        url: ENDPOINT,
        headers: { 'x-api-key': settings.apiKey, 'anthropic-version': API_VERSION },
        signal: request.signal,
        body: {
          model,
          max_tokens: request.maxOutputTokens ?? DEFAULT_MAX_TOKENS,
          system: request.system,
          messages: request.messages.map((message) => ({ role: message.role, content: message.content })),
          output_config: {
            effort: EFFORT,
            format: { type: 'json_schema', schema: toAnthropicJsonSchema(request.schema) },
          },
        },
      });
      const data = parseJsonOutput('anthropic', outputText(body), request.schema);
      const meta = isRecord(body) ? body : {};
      const usage = isRecord(meta.usage) ? usageOf(meta.usage.input_tokens, meta.usage.output_tokens) : undefined;
      return structuredResult('anthropic', data, typeof meta.model === 'string' ? meta.model : model, usage);
    },
  };
}
