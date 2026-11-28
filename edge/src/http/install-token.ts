/** HMAC keys shorter than this are refused. */
export const INSTALL_SECRET_MIN_LENGTH = 32;

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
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
 * Anonymous install token: `base64url(installId).base64url(HMAC-SHA256(installId, secret))`. It carries
 * no personal data; the install id only scopes rate limits.
 */
export async function issueInstallToken(secret: string, installId: string = crypto.randomUUID()): Promise<string> {
  const key = await signingKey(secret, 'sign');
  const id = encoder.encode(installId);
  const signature = new Uint8Array(await crypto.subtle.sign('HMAC', key, id));
  return `${toBase64Url(id)}.${toBase64Url(signature)}`;
}

/**
 * Returns the install id of a valid token, or `null`. The signature check uses `crypto.subtle.verify`,
 * which compares in constant time.
 */
export async function verifyInstallToken(secret: string, token: string): Promise<string | null> {
  const key = await signingKey(secret, 'verify');
  if (token.length > MAX_TOKEN_LENGTH) return null;
  const parts = token.split('.');
  if (parts.length !== 2) return null;
  const [encodedId = '', encodedSignature = ''] = parts;
  const id = fromBase64Url(encodedId);
  const signature = fromBase64Url(encodedSignature);
  if (id === undefined || signature === undefined) return null;
  const installId = new TextDecoder().decode(id);
  if (!UUID.test(installId)) return null;
  return (await crypto.subtle.verify('HMAC', key, signature, id)) ? installId : null;
}
