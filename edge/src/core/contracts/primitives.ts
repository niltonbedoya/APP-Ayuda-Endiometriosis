import { z } from 'zod';

/** Longest meal or ingredient name, in UTF-16 code units. */
export const MAX_NAME_CHARS = 120;
/** Longest tag or note, in UTF-16 code units. */
export const MAX_TEXT_CHARS = 300;

/** A string with at least one non-whitespace character (identifiers, names, disclaimers). */
export const NonBlankStringSchema = z.string().regex(/\S/, 'must not be blank');
