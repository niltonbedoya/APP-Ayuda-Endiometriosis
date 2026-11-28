import { ProviderError } from './errors.ts';
import { isRecord, parseOutput, postJson, usageOf } from './http.ts';
import { assertSchemaName, toProviderJsonSchema } from './json-schema.ts';
import { structuredResult } from './result.ts';
import type { AdapterSettings, LlmProvider, StructuredRequest, StructuredResult, TierModels } from './types.ts';

export const ANTHROPIC_DEFAULT_MODELS: TierModels = { base: 'claude-haiku-5-5', pro: 'claude-sonnet-5-5' };

const ENDPOINT = 'https://api.anthropic.com/v1/messages';
const API_VERSION = '2023-06-01';
/** The Messages API requires `max_tokens`. */
const DEFAULT_MAX_TOKENS = 4096;

function toolInput(body: unknown, toolName: string): unknown {
  if (!isRecord(body)) throw new ProviderError('anthropic', 'server_error');
  if (body.stop_reason === 'refusal') throw new ProviderError('anthropic', 'refused');
  // A tool call cut by max_tokens may carry a partial input.
  if (body.stop_reason === 'max_tokens') throw new ProviderError('anthropic', 'invalid_output');
  const blocks = Array.isArray(body.content) ? body.content : [];
  const call = blocks.find((block) => isRecord(block) && block.type === 'tool_use' && block.name === toolName);
  if (!isRecord(call)) throw new ProviderError('anthropic', 'invalid_output');
  return call.input;
}

/**
 * Anthropic Messages API. Structured output is obtained by forcing one tool whose `input_schema` is the
 * output JSON Schema; the tool input is the artifact.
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
          ...(request.temperature === undefined ? {} : { temperature: request.temperature }),
          system: request.system,
          messages: request.messages.map((message) => ({ role: message.role, content: message.content })),
          tools: [
            {
              name: request.schemaName,
              description: 'Return the structured result as the tool input.',
              input_schema: toProviderJsonSchema(request.schema),
            },
          ],
          tool_choice: { type: 'tool', name: request.schemaName },
        },
      });
      const data = parseOutput('anthropic', toolInput(body, request.schemaName), request.schema);
      const meta = isRecord(body) ? body : {};
      const usage = isRecord(meta.usage) ? usageOf(meta.usage.input_tokens, meta.usage.output_tokens) : undefined;
      return structuredResult('anthropic', data, typeof meta.model === 'string' ? meta.model : model, usage);
    },
  };
}
