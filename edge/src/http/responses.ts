/** Sent on every response. The API is JSON-only and never framed, cached or shared cross-origin. */
export const SECURITY_HEADERS: Readonly<Record<string, string>> = {
  'content-type': 'application/json; charset=utf-8',
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
  'referrer-policy': 'no-referrer',
  'x-frame-options': 'DENY',
  'content-security-policy': "default-src 'none'; frame-ancestors 'none'",
  'strict-transport-security': 'max-age=63072000; includeSubDomains',
};

export function json(body: unknown, status = 200, headers: Readonly<Record<string, string>> = {}): Response {
  return new Response(JSON.stringify(body), { status, headers: { ...SECURITY_HEADERS, ...headers } });
}

/** Stable error codes the apps can switch on. Bodies never carry upstream or internal details. */
export type ErrorCode =
  | 'not_found'
  | 'method_not_allowed'
  | 'origin_not_allowed'
  | 'unauthorized'
  | 'rate_limited'
  | 'unsupported_media_type'
  | 'payload_too_large'
  | 'invalid_json'
  | 'invalid_request'
  | 'unsupported_request_type'
  | 'service_unavailable'
  | 'internal_error';

const STATUS: Readonly<Record<ErrorCode, number>> = {
  not_found: 404,
  method_not_allowed: 405,
  origin_not_allowed: 403,
  unauthorized: 401,
  rate_limited: 429,
  unsupported_media_type: 415,
  payload_too_large: 413,
  invalid_json: 400,
  invalid_request: 400,
  unsupported_request_type: 422,
  service_unavailable: 503,
  internal_error: 500,
};

export function errorResponse(
  code: ErrorCode,
  headers: Readonly<Record<string, string>> = {},
  extra: Readonly<Record<string, unknown>> = {},
): Response {
  return json({ error: code, ...extra }, STATUS[code], headers);
}
