import { createHash } from 'node:crypto';
import { describe, expect, it } from 'vitest';
import type { Env } from '../../src/env.ts';
import { handleRequest, issueInstallToken, type RateLimiter } from '../../src/http/index.ts';
import {
  LEGAL_DOCUMENTS,
  LEGAL_EFFECTIVE_DATE,
  LEGAL_EFFECTIVE_DATE_TEXT,
  LEGAL_STYLE,
  LEGAL_VERSION,
  WELLNESS_DISCLAIMER_ID,
} from '../../src/legal/index.ts';

/**
 * M6: the privacy policy and the terms with the wellness disclaimer are public, static es-ES pages served by the
 * edge. The controller identity comes only from Worker vars; without it the pages answer 503 "not configured".
 */
const BASE = 'https://edge.test';
const SECRET = 'a-test-signing-secret-of-at-least-32-chars';
const CONTROLLER = 'Responsable de prueba <S.L.>';
const EMAIL = 'privacidad@example.test';
const configured: Env = { INSTALL_SIGNING_SECRET: SECRET, LEGAL_CONTROLLER_NAME: CONTROLLER, LEGAL_CONTACT_EMAIL: EMAIL };

function allowAll(): RateLimiter {
  return { allow: () => Promise.resolve(true) };
}

const deps = { rateLimiter: allowAll(), ipRateLimiter: allowAll(), log: () => undefined };

/** What a browser sends for a top-level navigation: a GET with no Origin header. */
function navigate(path: string, headers: Record<string, string> = {}): Request {
  return new Request(`${BASE}${path}`, {
    method: 'GET',
    headers: { accept: 'text/html', 'sec-fetch-mode': 'navigate', 'sec-fetch-dest': 'document', ...headers },
  });
}

const PAGES = ['/legal', '/legal/privacidad', '/legal/terminos'] as const;

describe('M6: legal pages', () => {
  it.each(PAGES)('serves %s to a plain browser navigation as es-ES HTML with the version and date', async (path) => {
    const res = await handleRequest(navigate(path), configured, deps);
    expect(res.status).toBe(200);
    expect(res.headers.get('content-type')).toBe('text/html; charset=utf-8');
    const html = await res.text();
    expect(html.startsWith('<!doctype html>')).toBe(true);
    expect(html).toContain('<html lang="es-ES">');
    expect(html).toContain('<meta charset="utf-8">');
    expect(html).toContain(`Versión ${LEGAL_VERSION}`);
    expect(html).toContain(`en vigor desde el <time datetime="${LEGAL_EFFECTIVE_DATE}">${LEGAL_EFFECTIVE_DATE_TEXT}</time>`);
    expect([LEGAL_VERSION, LEGAL_EFFECTIVE_DATE]).toEqual(['v5', '2026-11-29']);
  });

  it.each(PAGES)('keeps the security headers on %s and allows only the hashed inline style: no scripts, no external assets', async (path) => {
    const res = await handleRequest(navigate(path), configured, deps);
    const hash = createHash('sha256').update(LEGAL_STYLE, 'utf8').digest('base64');
    expect(res.headers.get('content-security-policy')).toBe(
      `default-src 'none'; style-src 'sha256-${hash}'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`,
    );
    expect(res.headers.get('x-content-type-options')).toBe('nosniff');
    expect(res.headers.get('referrer-policy')).toBe('no-referrer');
    expect(res.headers.get('x-frame-options')).toBe('DENY');
    expect(res.headers.get('strict-transport-security')).toBe('max-age=63072000; includeSubDomains');
    expect(res.headers.get('cache-control')).toBe('no-store');
    expect(res.headers.get('set-cookie')).toBeNull();
    expect(res.headers.get('access-control-allow-origin')).toBeNull();
    const html = await res.text();
    expect(html).not.toMatch(/<script|<link|<img|<iframe|<form|\son[a-z]+=|src=/i);
    expect(html).toContain(`<style>${LEGAL_STYLE}</style>`);
    // Links point only at the other legal pages, the contact address or the AEPD.
    for (const [, href] of html.matchAll(/href="([^"]*)"/g)) {
      expect(href).toMatch(/^(\/legal(\/privacidad|\/terminos)?|mailto:privacidad@example\.test|https:\/\/www\.aepd\.es\/)$/);
    }
  });

  it('shows the controller name and contact address from the Worker vars, HTML-escaped', async () => {
    for (const path of ['/legal/privacidad', '/legal/terminos']) {
      const html = await (await handleRequest(navigate(path), configured, deps)).text();
      expect(html).toContain('Responsable de prueba &lt;S.L.&gt;');
      expect(html).not.toContain(CONTROLLER);
      expect(html).toContain(`<a href="mailto:${EMAIL}">${EMAIL}</a>`);
    }
  });

  it('the privacy policy names, in plain words, each kind of data the app sends today (a fixed list, not read from the contract), and the terms point to "Cuándo consultar"', async () => {
    const privacy = await (await handleRequest(navigate('/legal/privacidad'), configured, deps)).text();
    for (const words of ['molestia física', 'energía', 'hinchazón', 'flujo menstrual', 'fase actual de tu ciclo', 'fases previstas', 'cocinar por lotes', 'tu menú actual', 'el mensaje que escribas', 'artículo 9.2.a', 'Agencia Española de Protección de Datos', 'Borrar todos mis datos', 'Exportar mis registros', 'SQLCipher', 'Google Gemini', 'Cloudflare', '18 años']) {
      expect(privacy).toContain(words);
    }
    const terms = await (await handleRequest(navigate('/legal/terminos'), configured, deps)).text();
    for (const words of ['Cuándo consultar', 'sin finalidad médica ni diagnóstica', 'no sustituye', 'legislación española']) {
      expect(terms).toContain(words);
    }
    // The apps link the wellness disclaimer to /legal/terminos#aviso-de-bienestar (shared ConsentDocument).
    expect(WELLNESS_DISCLAIMER_ID).toBe('aviso-de-bienestar');
    expect(terms).toContain('<section id="aviso-de-bienestar"><h2>Aviso de bienestar</h2>');
  });

  it('the privacy policy says the notas del día stay encrypted on the phone, are never sent or exported, and are erased with "Borrar todos mis datos" (S4)', async () => {
    const privacy = await (await handleRequest(navigate('/legal/privacidad'), configured, deps)).text();
    for (const words of ['notas del día', '500 caracteres', 'nunca se envían a nuestro servidor', 'no forman parte de «Exportar mis registros»', 'tus notas del día y tu consentimiento']) {
      expect(privacy).toContain(words);
    }
  });

  it('the index links to both documents', async () => {
    const html = await (await handleRequest(navigate('/legal'), configured, deps)).text();
    expect(html).toContain('href="/legal/privacidad"');
    expect(html).toContain('href="/legal/terminos"');
    expect(LEGAL_DOCUMENTS.map((doc) => doc.path)).toEqual(['/legal/privacidad', '/legal/terminos']);
  });

  it.each([
    ['both vars missing', {}],
    ['an empty name', { LEGAL_CONTROLLER_NAME: '', LEGAL_CONTACT_EMAIL: EMAIL }],
    ['a blank email', { LEGAL_CONTROLLER_NAME: CONTROLLER, LEGAL_CONTACT_EMAIL: '   ' }],
    ['no email', { LEGAL_CONTROLLER_NAME: CONTROLLER }],
  ])('answers 503 "not configured" in plain text with %s', async (_, vars) => {
    for (const path of PAGES) {
      const res = await handleRequest(navigate(path), { INSTALL_SIGNING_SECRET: SECRET, ...vars }, deps);
      expect(res.status).toBe(503);
      expect(res.headers.get('content-type')).toBe('text/plain; charset=utf-8');
      expect(res.headers.get('content-security-policy')).toBe("default-src 'none'; frame-ancestors 'none'");
      expect(await res.text()).toBe('not configured');
    }
  });

  it('serves only GET: any other method gets 405 with Allow: GET', async () => {
    const res = await handleRequest(new Request(`${BASE}/legal/privacidad`, { method: 'POST', body: '{}' }), configured, deps);
    expect(res.status).toBe(405);
    expect(res.headers.get('allow')).toBe('GET');
  });

  it('an unknown page under /legal is 404, like any unknown route', async () => {
    const res = await handleRequest(navigate('/legal/cookies'), configured, deps);
    expect(res.status).toBe(404);
    expect(await res.json()).toEqual({ error: 'not_found' });
  });

  it('a static legal page is served even when a browser adds an Origin header', async () => {
    const res = await handleRequest(navigate('/legal/terminos', { origin: 'https://play.google.com' }), configured, deps);
    expect(res.status).toBe(200);
    expect(res.headers.get('access-control-allow-origin')).toBeNull();
  });
});

describe('M6: the API rules are unchanged next to the legal pages', () => {
  it('the API still refuses any request with an Origin header, and every preflight', async () => {
    const token = await issueInstallToken(SECRET, '3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b');
    const agent = new Request(`${BASE}/v1/agent`, {
      method: 'POST',
      headers: { origin: 'https://evil.example', authorization: `Bearer ${token}`, 'content-type': 'application/json' },
      body: '{}',
    });
    expect((await handleRequest(agent, configured, deps)).status).toBe(403);
    const install = new Request(`${BASE}/v1/install`, { method: 'POST', headers: { origin: 'https://evil.example' } });
    expect((await handleRequest(install, configured, deps)).status).toBe(403);
    const health = new Request(`${BASE}/health`, { headers: { origin: 'https://evil.example' } });
    expect((await handleRequest(health, configured, deps)).status).toBe(403);
    const preflight = new Request(`${BASE}/legal/privacidad`, { method: 'OPTIONS', headers: { origin: 'https://evil.example' } });
    expect((await handleRequest(preflight, configured, deps)).status).toBe(403);
  });

  it('the API stays JSON-only with its strict CSP, and works without the legal vars', async () => {
    const res = await handleRequest(new Request(`${BASE}/health`), { INSTALL_SIGNING_SECRET: SECRET }, deps);
    expect(res.status).toBe(200);
    expect(res.headers.get('content-type')).toBe('application/json; charset=utf-8');
    expect(res.headers.get('content-security-policy')).toBe("default-src 'none'; frame-ancestors 'none'");
    expect(await res.json()).toEqual({ status: 'ok' });
  });
});
