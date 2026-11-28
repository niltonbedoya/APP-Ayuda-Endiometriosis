import type { Disclaimer, RiskProfile } from '../contracts/index.ts';
import { sortedUnique } from './text.ts';

/**
 * SAF-5 (rules-v1 §2.4): the disclaimers a supplement fact sheet must carry for the profile, sorted and
 * unique. The general one always applies; a missing profile counts as no flags.
 */
export function requiredDisclaimers(profile: RiskProfile | undefined): Disclaimer[] {
  const disclaimers: Disclaimer[] = ['GENERAL_NOT_MEDICAL_ADVICE'];
  if (profile?.pregnant) disclaimers.push('PREGNANCY');
  if (profile?.breastfeeding) disclaimers.push('BREASTFEEDING');
  if (profile?.anticoagulants) disclaimers.push('ANTICOAGULANTS');
  return sortedUnique(disclaimers);
}
