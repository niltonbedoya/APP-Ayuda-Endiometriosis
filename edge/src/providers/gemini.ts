import { ProviderError } from './errors.ts';
import { isRecord, parseJsonOutput, postJson, usageOf } from './http.ts';
import { assertSchemaName, toGeminiJsonSchema } from './json-schema.ts';
import type { AdapterSettings, LlmProvider, StructuredRequest, StructuredResult, TierModels } from './types.ts';
import { structuredResult } from './result.ts';

/** Rolling aliases, so the edge follows Google's current Flash models without code changes. */
export const GEMINI_DEFAULT_MODELS: TierModels = { base: 'gemini-flash-lite-latest', pro: 'gemini-flash-latest' };

const ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/models';

function candidateText(body: unknown): string {
  if (!isRecord(body)) throw new ProviderError('gemini', 'server_error');
  if (isRecord(body.promptFeedback) && body.promptFeedback.blockReason !== undefined) {
    throw new ProviderError('gemini', 'refused');
  }
  const candidate = Array.isArray(body.candidates) ? body.candidates[0] : undefined;
  if (!isRecord(candidate)) throw new ProviderError('gemini', 'invalid_output');
  if (candidate.finishReason === 'SAFETY' || candidate.finishReason === 'PROHIBITED_CONTENT') {
    throw new ProviderError('gemini', 'refused');
  }
  if (candidate.finishReason !== undefined && candidate.finishReason !== 'STOP') {
    throw new ProviderError('gemini', 'invalid_output');
  }
  const parts = isRecord(candidate.content) && Array.isArray(candidate.content.parts) ? candidate.content.parts : [];
  return parts.map((part) => (isRecord(part) && typeof part.text === 'string' ? part.text : '')).join('');
}

/** Gemini `generateContent` with `responseJsonSchema`; the key travels in `x-goog-api-key`, never the URL. */
export function createGeminiProvider(settings: AdapterSettings): LlmProvider {
  return {
    id: 'gemini',
    async generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
      assertSchemaName(request.schemaName);
      const model = settings.models[request.tier];
      const body = await postJson({
        fetch: settings.fetch,
        provider: 'gemini',
        url: `${ENDPOINT}/${encodeURIComponent(model)}:generateContent`,
        headers: { 'x-goog-api-key': settings.apiKey },
        signal: request.signal,
        body: {
          systemInstruction: { parts: [{ text: request.system }] },
          contents: request.messages.map((message) => ({
            role: message.role === 'assistant' ? 'model' : 'user',
            parts: [{ text: message.content }],
          })),
          generationConfig: {
            responseMimeType: 'application/json',
            responseJsonSchema: toGeminiJsonSchema(request.schema),
            ...(request.temperature === undefined ? {} : { temperature: request.temperature }),
            ...(request.maxOutputTokens === undefined ? {} : { maxOutputTokens: request.maxOutputTokens }),
            ...(settings.thinkingLevel === undefined ? {} : { thinkingConfig: { thinkingLevel: settings.thinkingLevel } }),
          },
        },
      });
      const data = parseJsonOutput('gemini', candidateText(body), request.schema);
      const meta = isRecord(body) ? body : {};
      const usage = isRecord(meta.usageMetadata)
        ? usageOf(meta.usageMetadata.promptTokenCount, meta.usageMetadata.candidatesTokenCount)
        : undefined;
      return structuredResult('gemini', data, typeof meta.modelVersion === 'string' ? meta.modelVersion : model, usage);
    },
  };
}
