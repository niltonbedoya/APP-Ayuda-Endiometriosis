import { z } from 'zod';

export const AuditStatusSchema = z.enum(['APPROVED', 'REJECTED_WITH_RETRY']);
export type AuditStatus = z.infer<typeof AuditStatusSchema>;

/** Output of the `auditor` gate (WEL-5). `payload` is the audited artifact, validated by its own contract. */
export const AuditReportSchema = z.strictObject({
  status: AuditStatusSchema,
  contract_violations: z.array(z.string()),
  safety_violations: z.array(z.string()),
  atomic_parity_verified: z.boolean(),
  payload: z.unknown(),
});
export type AuditReport = z.infer<typeof AuditReportSchema>;
