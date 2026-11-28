/** Longest free-text message the gateway accepts, in UTF-16 code units. */
export const MAX_MESSAGE_CHARS = 1000;

const FORMAT_CHARS = /\p{Cf}/gu;
const VARIATION_SELECTORS = /[\u{FE00}-\u{FE0F}\u{E0100}-\u{E01EF}]/gu;
const CONTROL_AND_SEPARATORS = /[\p{Cc}\p{Zl}\p{Zp}]/gu;
const WHITESPACE_RUN = /\s+/gu;

/**
 * Folds look-alike compatibility forms (NFKC) and removes invisible characters that can split or hide
 * words: format characters (zero-width, bidi overrides) and variation selectors.
 */
export function foldLookalikes(text: string): string {
  return text.normalize('NFKC').replace(FORMAT_CHARS, '').replace(VARIATION_SELECTORS, '');
}

/**
 * Input hygiene for user free text (OWASP LLM01): NFKC folds look-alike compatibility forms, format
 * characters (zero-width, bidi overrides) are removed so they cannot split or hide words, control
 * characters and line separators become spaces, whitespace collapses and the result is capped in code
 * points. Triage runs on this text, so a red flag hidden with zero-width characters is still found.
 * It lives with the contracts because `AgentRequest` defines "blank" as empty after this function.
 */
export function sanitizeUserText(text: string, maxChars: number = MAX_MESSAGE_CHARS): string {
  const cleaned = foldLookalikes(text)
    .replace(CONTROL_AND_SEPARATORS, ' ')
    .replace(WHITESPACE_RUN, ' ')
    .trim();
  return Array.from(cleaned).slice(0, maxChars).join('');
}
