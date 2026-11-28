import { ProviderError } from './errors.ts';
import { isRecord, parseJsonOutput, postJson, usageOf } from './http.ts';
import { assertSchemaName, isStrictCompatible, toProviderJsonSchema } from './json-schema.ts';
import { structuredResult } from './result.ts';
import type { AdapterSettings, LlmProvider, ProviderId, StructuredRequest, StructuredResult } from './types.ts';

interface Dialect {
  readonly id: Extract<ProviderId, 'openai' | 'openrouter'>;
  readonly url: string;
  /** OpenAI replaced `max_tokens` with `max_completion_tokens`; OpenRouter keeps `max_tokens`. */
  readonly maxTokensField: 'max_completion_tokens' | 'max_tokens';
}

function messageContent(id: ProviderId, body: unknown): string {
  if (!isRecord(body)) throw new ProviderError(id, 'server_error');
  const choice = Array.isArray(body.choices) ? body.choices[0] : undefined;
  if (!isRecord(choice) || !isRecord(choice.message)) throw new ProviderError(id, 'invalid_output');
  if (typeof choice.message.refusal === 'string' && choice.message.refusal !== '') {
    throw new ProviderError(id, 'refused');
  }
  if (choice.finish_reason === 'content_filter') throw new ProviderError(id, 'refused');
  if (choice.finish_reason === 'length' || typeof choice.message.content !== 'string') {
    throw new ProviderError(id, 'invalid_output');
  }
  return choice.message.content;
}

/** Chat Completions with `response_format: json_schema`, shared by OpenAI and OpenRouter. */
function createOpenAiCompatibleProvider(dialect: Dialect, settings: AdapterSettings): LlmProvider {
  return {
    id: dialect.id,
    async generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
      assertSchemaName(request.schemaName);
      const model = settings.models[request.tier];
      const schema = toProviderJsonSchema(request.schema);
      const body = await postJson({
        fetch: settings.fetch,
        provider: dialect.id,
        url: dialect.url,
        headers: { authorization: `Bearer ${settings.apiKey}` },
        signal: request.signal,
        body: {
          model,
          messages: [
            { role: 'system', content: request.system },
            ...request.messages.map((message) => ({ role: message.role, content: message.content })),
          ],
          response_format: {
            type: 'json_schema',
            json_schema: { name: request.schemaName, schema, strict: isStrictCompatible(schema) },
          },
          ...(request.temperature === undefined ? {} : { temperature: request.temperature }),
          ...(request.maxOutputTokens === undefined ? {} : { [dialect.maxTokensField]: request.maxOutputTokens }),
        },
      });
      const data = parseJsonOutput(dialect.id, messageContent(dialect.id, body), request.schema);
      const meta = isRecord(body) ? body : {};
      const usage = isRecord(meta.usage) ? usageOf(meta.usage.prompt_tokens, meta.usage.completion_tokens) : undefined;
      return structuredResult(dialect.id, data, typeof meta.model === 'string' ? meta.model : model, usage);
    },
  };
}

export function createOpenAiProvider(settings: AdapterSettings): LlmProvider {
  return createOpenAiCompatibleProvider(
    { id: 'openai', url: 'https://api.openai.com/v1/chat/completions', maxTokensField: 'max_completion_tokens' },
    settings,
  );
}

export function createOpenRouterProvider(settings: AdapterSettings): LlmProvider {
  return createOpenAiCompatibleProvider(
    { id: 'openrouter', url: 'https://openrouter.ai/api/v1/chat/completions', maxTokensField: 'max_tokens' },
    settings,
  );
}
