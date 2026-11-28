import type { ErrorCode } from './responses.ts';

/** Largest accepted body for every request type but `NUTRITION_REPLACE`: a check-in plus a short message is < 4 KB. */
export const MAX_BODY_BYTES = 32 * 1024;

/**
 * Largest accepted `NUTRITION_REPLACE` body, which carries the whole current 7-day plan: a deliberately
 * heavy one (5 meals a day, 10 ingredients each, long names, its grocery list) is about 85 KB, so 128 KiB
 * keeps 1.5x headroom. The plan contract also bounds meals, ingredients, tags and text, so bytes are never
 * the only limit on what reaches the planner prompt.
 */
export const MAX_REPLACE_BODY_BYTES = 128 * 1024;

/**
 * The cap for a parsed body: `MAX_REPLACE_BODY_BYTES` for an object whose `type` is `NUTRITION_REPLACE`,
 * `MAX_BODY_BYTES` for anything else (other types, no type, arrays, primitives).
 */
export function bodyLimitFor(value: unknown): number {
  const type = typeof value === 'object' && value !== null ? (value as { readonly type?: unknown }).type : undefined;
  return type === 'NUTRITION_REPLACE' ? MAX_REPLACE_BODY_BYTES : MAX_BODY_BYTES;
}

export type BodyResult =
  /** `size` is the larger of the bytes read and the declared Content-Length. */
  | { readonly ok: true; readonly value: unknown; readonly size: number }
  | { readonly ok: false; readonly error: Extract<ErrorCode, 'unsupported_media_type' | 'payload_too_large' | 'invalid_json'> };

function isJsonContentType(header: string | null): boolean {
  return header?.split(';')[0]?.trim().toLowerCase() === 'application/json';
}

/** Reads at most `maxBytes`, whatever Content-Length claims, so a lying or missing header cannot bypass it. */
async function readCapped(body: ReadableStream<Uint8Array>, maxBytes: number): Promise<Uint8Array | undefined> {
  const reader = body.getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > maxBytes) {
      await reader.cancel();
      return undefined;
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return bytes;
}

/** JSON-only body parsing with a hard size cap and strict UTF-8 decoding. */
export async function readJsonBody(request: Request, maxBytes: number = MAX_BODY_BYTES): Promise<BodyResult> {
  if (!isJsonContentType(request.headers.get('content-type'))) return { ok: false, error: 'unsupported_media_type' };
  const header = Number(request.headers.get('content-length') ?? '0');
  const declared = Number.isFinite(header) ? header : 0;
  if (declared > maxBytes) return { ok: false, error: 'payload_too_large' };
  const bytes = request.body === null ? new Uint8Array() : await readCapped(request.body, maxBytes);
  if (bytes === undefined) return { ok: false, error: 'payload_too_large' };
  try {
    const value: unknown = JSON.parse(new TextDecoder('utf-8', { fatal: true, ignoreBOM: false }).decode(bytes));
    return { ok: true, value, size: Math.max(declared, bytes.byteLength) };
  } catch {
    return { ok: false, error: 'invalid_json' };
  }
}
