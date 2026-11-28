import type { ErrorCode } from './responses.ts';

/** Largest accepted request body. An agent request is a check-in plus a short message. */
export const MAX_BODY_BYTES = 32 * 1024;

export type BodyResult =
  | { readonly ok: true; readonly value: unknown }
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
  const declared = Number(request.headers.get('content-length') ?? '0');
  if (declared > maxBytes) return { ok: false, error: 'payload_too_large' };
  const bytes = request.body === null ? new Uint8Array() : await readCapped(request.body, maxBytes);
  if (bytes === undefined) return { ok: false, error: 'payload_too_large' };
  try {
    return { ok: true, value: JSON.parse(new TextDecoder('utf-8', { fatal: true, ignoreBOM: false }).decode(bytes)) };
  } catch {
    return { ok: false, error: 'invalid_json' };
  }
}
