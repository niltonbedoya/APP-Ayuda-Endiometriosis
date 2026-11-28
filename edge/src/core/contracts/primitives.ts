import { z } from 'zod';

/** A string with at least one non-whitespace character (identifiers, names, disclaimers). */
export const NonBlankStringSchema = z.string().regex(/\S/, 'must not be blank');
