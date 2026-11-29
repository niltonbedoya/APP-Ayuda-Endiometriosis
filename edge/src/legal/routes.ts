import type { Env } from '../env.ts';
import { errorResponse, SECURITY_HEADERS } from '../http/responses.ts';
import { PRIVACY_POLICY, TERMS_OF_USE } from './documents.ts';
import { type LegalIdentity, legalStyleHash, renderLegalDocument, renderLegalIndex } from './render.ts';

const PAGES: Readonly<Record<string, (identity: LegalIdentity) => string>> = {
  '/legal': renderLegalIndex,
  [PRIVACY_POLICY.path]: (identity) => renderLegalDocument(PRIVACY_POLICY, identity),
  [TERMS_OF_USE.path]: (identity) => renderLegalDocument(TERMS_OF_USE, identity),
};

/** True for every path the legal pages own, known or not (`/legal/x` is a 404 from here). */
export function isLegalPath(pathname: string): boolean {
  return pathname === '/legal' || pathname.startsWith('/legal/');
}

/** The controller identity from the Worker vars, or `undefined` when either is missing or blank. */
export function legalIdentity(env: Env): LegalIdentity | undefined {
  const controllerName = env.LEGAL_CONTROLLER_NAME?.trim() ?? '';
  const contactEmail = env.LEGAL_CONTACT_EMAIL?.trim() ?? '';
  return controllerName === '' || contactEmail === '' ? undefined : { controllerName, contactEmail };
}

function notConfigured(): Response {
  return new Response('not configured', {
    status: 503,
    headers: { ...SECURITY_HEADERS, 'content-type': 'text/plain; charset=utf-8' },
  });
}

/**
 * The public, static legal pages (M6). A browser opens them with a plain top-level GET; they set no cookie, run no
 * script and load nothing else, and the CSP allows only their own inline style. Without the controller identity
 * they answer 503 "not configured" rather than publish a text with no controller.
 */
export async function legalPage(request: Request, env: Env): Promise<Response> {
  const { pathname } = new URL(request.url);
  const render = PAGES[pathname];
  if (render === undefined) return errorResponse('not_found');
  if (request.method !== 'GET') return errorResponse('method_not_allowed', { allow: 'GET' });
  const identity = legalIdentity(env);
  if (identity === undefined) return notConfigured();
  return new Response(render(identity), {
    status: 200,
    headers: {
      ...SECURITY_HEADERS,
      'content-type': 'text/html; charset=utf-8',
      'content-security-policy': `default-src 'none'; style-src ${await legalStyleHash()}; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`,
    },
  });
}
