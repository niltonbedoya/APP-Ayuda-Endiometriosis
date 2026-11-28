/** HMAC keys shorter than this are refused. */
export const INSTALL_SECRET_MIN_LENGTH = 32;
/** An install token is accepted for 30 days after its issue time; then the app installs again (401). */
export const INSTALL_TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1000;
/** Clock skew tolerated for an issue time ahead of the gateway clock; anything further ahead is refused. */
export const INSTALL_TOKEN_MAX_FUTURE_SKEW_MS = 5 * 60 * 1000;

/** Signed payload: `<install id>:<issue time in whole epoch seconds, canonical decimal>`. */
const PAYLOAD = /^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}):(0|[1-9][0-9]{0,10})$/;
const BASE64URL = /^[A-Za-z0-9_-]+$/;
const MAX_TOKEN_LENGTH = 256;
const encoder = new TextEncoder();

function toBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}

function fromBase64Url(text: string): Uint8Array<ArrayBuffer> | undefined {
  if (!BASE64URL.test(text)) return undefined;
  try {
    const binary = atob(text.replaceAll('-', '+').replaceAll('_', '/'));
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
    // Only the canonical encoding is accepted, so each token has exactly one spelling.
    return toBase64Url(bytes) === text ? bytes : undefined;
  } catch {
    return undefined;
  }
}

function signingKey(secret: string, usage: 'sign' | 'verify'): Promise<CryptoKey> {
  if (secret.length < INSTALL_SECRET_MIN_LENGTH) {
    throw new RangeError(`the install signing secret must have at least ${INSTALL_SECRET_MIN_LENGTH} characters`);
  }
  return crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, [usage]);
}

/**
 * Anonymous install token: `base64url(payload).base64url(HMAC-SHA256(payload, secret))`, with payload
 * `<installId>:<issuedAtSeconds>`. It carries no personal data: the install id only scopes rate limits,
 * and the issue time (rounded down to the second) bounds the token's life to `INSTALL_TOKEN_TTL_MS`.
 */
export async function issueInstallToken(
  secret: string,
  installId: string = crypto.randomUUID(),
  issuedAtMs: number = Date.now(),
): Promise<string> {
  const key = await signingKey(secret, 'sign');
  const payload = encoder.encode(`${installId}:${Math.floor(issuedAtMs / 1000)}`);
  const signature = new Uint8Array(await crypto.subtle.sign('HMAC', key, payload));
  return `${toBase64Url(payload)}.${toBase64Url(signature)}`;
}

/**
 * Returns the install id of a valid, unexpired token at `nowMs`, or `null`. A token without an issue time
 * (the format before expiry existed), older than `INSTALL_TOKEN_TTL_MS`, or issued more than
 * `INSTALL_TOKEN_MAX_FUTURE_SKEW_MS` ahead of `nowMs` is invalid. The signature check uses
 * `crypto.subtle.verify`, which compares in constant time.
 */
export async function verifyInstallToken(secret: string, token: string, nowMs: number = Date.now()): Promise<string | null> {
  const key = await signingKey(secret, 'verify');
  if (token.length > MAX_TOKEN_LENGTH) return null;
  const parts = token.split('.');
  if (parts.length !== 2) return null;
  const [encodedPayload = '', encodedSignature = ''] = parts;
  const payload = fromBase64Url(encodedPayload);
  const signature = fromBase64Url(encodedSignature);
  if (payload === undefined || signature === undefined) return null;
  const match = PAYLOAD.exec(new TextDecoder().decode(payload));
  if (match === null) return null;
  if (!(await crypto.subtle.verify('HMAC', key, signature, payload))) return null;
  const [, installId = '', issuedAtSeconds = ''] = match;
  const ageMs = nowMs - Number(issuedAtSeconds) * 1000;
  return ageMs <= INSTALL_TOKEN_TTL_MS && ageMs >= -INSTALL_TOKEN_MAX_FUTURE_SKEW_MS ? installId : null;
}
