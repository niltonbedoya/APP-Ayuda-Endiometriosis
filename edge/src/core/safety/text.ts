const COMBINING_MARKS = /[̀-ͯ]/g;
const UPPERCASE_ASCII = /[A-Z]/g;
const NOT_ASCII_ALPHANUMERIC = /[^a-z0-9]+/g;

/** Precomposed Latin letters folded to their base letter; any other non-ASCII character becomes a space. */
const FOLDS: Readonly<Record<string, string>> = Object.fromEntries(
  (
    [
      ['a', 'áàâäãå'],
      ['e', 'éèêë'],
      ['i', 'íìîï'],
      ['o', 'óòôöõ'],
      ['u', 'úùûü'],
      ['n', 'ñ'],
      ['c', 'ç'],
    ] as const
  ).flatMap(([base, accented]) => [...accented, ...accented.toUpperCase()].map((char) => [char, base])),
);
const FOLDABLE = new RegExp(`[${Object.keys(FOLDS).join('')}]`, 'g');

/**
 * rules-v1 §2.3 step 1, byte-for-byte with the Kotlin shared domain: strip combining marks
 * U+0300–U+036F, fold the listed accented letters, lowercase ASCII only, turn every other character
 * outside [a-z0-9] into a space, collapse runs and trim. `ß` and `ā` therefore become spaces.
 */
export function normalizeText(text: string): string {
  return text
    .replace(COMBINING_MARKS, '')
    .replace(FOLDABLE, (char) => FOLDS[char] ?? ' ')
    .replace(UPPERCASE_ASCII, (char) => char.toLowerCase())
    .replace(NOT_ASCII_ALPHANUMERIC, ' ')
    .trim();
}

export function tokenize(text: string): string[] {
  const normalized = normalizeText(text);
  return normalized === '' ? [] : normalized.split(' ');
}

/** Unicode code point order (not UTF-16 code unit order, never locale-aware). */
export function compareCodePoints(a: string, b: string): number {
  let index = 0;
  while (index < a.length && index < b.length) {
    const left = a.codePointAt(index) ?? 0;
    const right = b.codePointAt(index) ?? 0;
    if (left !== right) return left < right ? -1 : 1;
    index += left > 0xffff ? 2 : 1;
  }
  if (index < a.length) return 1;
  return index < b.length ? -1 : 0;
}

export function sortedUnique<T extends string>(values: Iterable<T>): T[] {
  return [...new Set(values)].sort(compareCodePoints);
}
