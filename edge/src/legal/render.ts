import {
  LEGAL_CHROME,
  LEGAL_DOCUMENTS,
  LEGAL_EFFECTIVE_DATE,
  LEGAL_EFFECTIVE_DATE_TEXT,
  LEGAL_VERSION,
  type LegalBlock,
  type LegalDocument,
  PRIVACY_POLICY,
  TERMS_OF_USE,
} from './documents.ts';

/** The controller identity, from the Worker vars. Never a default: without it the pages are not served. */
export interface LegalIdentity {
  readonly controllerName: string;
  readonly contactEmail: string;
}

/**
 * The pages' only style, inline. The CSP allows exactly this text by its SHA-256 hash: no other style, no script,
 * no font, no image, no external asset.
 */
export const LEGAL_STYLE = [
  ':root{color-scheme:light dark;--bg:#fbf8f4;--fg:#2b2a33;--muted:#5d5a66;--accent:#7a3f6b;--line:#e4ddd5}',
  '@media (prefers-color-scheme:dark){:root{--bg:#1d1b22;--fg:#eeeaf2;--muted:#bdb7c6;--accent:#e3a9d4;--line:#3a3642}}',
  'body{margin:0;background:var(--bg);color:var(--fg);font:1.0625rem/1.6 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}',
  'main{max-width:42rem;margin:0 auto;padding:1.5rem 1rem 3rem}',
  'h1{font-size:1.75rem;line-height:1.25;margin:0 0 .5rem}',
  'h2{font-size:1.2rem;margin:2rem 0 .5rem}',
  'p,li{overflow-wrap:anywhere}',
  'a{color:var(--accent)}',
  '.meta{color:var(--muted);margin:0 0 1.5rem}',
  'nav{border-top:1px solid var(--line);margin-top:2.5rem;padding-top:1rem}',
  'nav a{display:inline-block;min-height:44px;line-height:44px;margin-right:1.25rem}',
].join('');

let styleHash: Promise<string> | undefined;

/** `'sha256-…'` of [LEGAL_STYLE], computed once per isolate. */
export function legalStyleHash(): Promise<string> {
  styleHash ??= crypto.subtle.digest('SHA-256', new TextEncoder().encode(LEGAL_STYLE)).then((digest) => {
    let binary = '';
    for (const byte of new Uint8Array(digest)) binary += String.fromCharCode(byte);
    return `'sha256-${btoa(binary)}'`;
  });
  return styleHash;
}

export function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function link(href: string, label: string): string {
  return `<a href="${escapeHtml(href)}">${escapeHtml(label)}</a>`;
}

/** Escapes [text], then fills the placeholders of `documents.ts` (they hold only `{`, `}` and letters). */
function inline(text: string, identity: LegalIdentity): string {
  const email = identity.contactEmail;
  const placeholders: Readonly<Record<string, string>> = {
    '{responsable}': escapeHtml(identity.controllerName),
    '{contacto}': link(`mailto:${email}`, email),
    '{privacidad}': link(PRIVACY_POLICY.path, LEGAL_CHROME.privacyLink),
    '{terminos}': link(TERMS_OF_USE.path, LEGAL_CHROME.termsLink),
    '{aepd}': link('https://www.aepd.es/', 'www.aepd.es'),
  };
  return escapeHtml(text).replace(/\{[a-z]+\}/g, (token) => placeholders[token] ?? token);
}

function block(content: LegalBlock, identity: LegalIdentity): string {
  if (typeof content === 'string') return `<p>${inline(content, identity)}</p>`;
  return `<ul>${content.list.map((item) => `<li>${inline(item, identity)}</li>`).join('')}</ul>`;
}

function page(title: string, body: string): string {
  return [
    '<!doctype html>',
    '<html lang="es-ES">',
    '<head>',
    '<meta charset="utf-8">',
    '<meta name="viewport" content="width=device-width, initial-scale=1">',
    '<meta name="referrer" content="no-referrer">',
    `<title>${escapeHtml(title)} · Marea</title>`,
    `<style>${LEGAL_STYLE}</style>`,
    '</head>',
    `<body><main>${body}`,
    `<nav aria-label="${LEGAL_CHROME.indexTitle}">${link('/legal', LEGAL_CHROME.indexTitle)}${LEGAL_DOCUMENTS.map((doc) => link(doc.path, doc.title)).join('')}</nav>`,
    '</main></body>',
    '</html>',
  ].join('\n');
}

function meta(): string {
  return `<p class="meta">${LEGAL_CHROME.versionPrefix} ${LEGAL_VERSION}, ${LEGAL_CHROME.effectiveFrom} <time datetime="${LEGAL_EFFECTIVE_DATE}">${LEGAL_EFFECTIVE_DATE_TEXT}</time>.</p>`;
}

export function renderLegalDocument(doc: LegalDocument, identity: LegalIdentity): string {
  const sections = doc.sections
    .map((section) => {
      const id = section.id === undefined ? '' : ` id="${escapeHtml(section.id)}"`;
      return `<section${id}><h2>${escapeHtml(section.heading)}</h2>${section.blocks.map((b) => block(b, identity)).join('')}</section>`;
    })
    .join('');
  return page(doc.title, `<h1>${escapeHtml(doc.title)}</h1>${meta()}${sections}`);
}

export function renderLegalIndex(identity: LegalIdentity): string {
  const items = LEGAL_DOCUMENTS.map((doc) => `<li>${link(doc.path, doc.title)}: ${escapeHtml(doc.summary)}</li>`).join('');
  return page(
    LEGAL_CHROME.indexTitle,
    `<h1>${LEGAL_CHROME.indexHeading}</h1>${meta()}<ul>${items}</ul><p>${inline(LEGAL_CHROME.indexIdentity, identity)}</p>`,
  );
}
