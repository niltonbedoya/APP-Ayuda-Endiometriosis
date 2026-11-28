import { describe, expect, it } from 'vitest';
import { AuditReportSchema } from '../../src/core/contracts/index.ts';
import { auditReport, issues } from '../fixtures/contracts.ts';

describe('AuditReport contract', () => {
  it('accepts a valid report', () => {
    expect(issues(AuditReportSchema, auditReport)).toEqual([]);
  });

  it('accepts any payload, including a rejected raw artifact', () => {
    const rejected = { ...auditReport, status: 'REJECTED_WITH_RETRY', payload: 'raw text' };
    expect(issues(AuditReportSchema, rejected)).toEqual([]);
  });

  it.each([
    ['an unknown status', { status: 'PENDING' }, 'status:invalid_value'],
    ['a non-boolean parity flag', { atomic_parity_verified: 'yes' }, 'atomic_parity_verified:invalid_type'],
    ['non-string violations', { safety_violations: [1] }, 'safety_violations.0:invalid_type'],
    ['an unknown key', { reviewer: 'llm' }, ':unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(AuditReportSchema, { ...auditReport, ...override })).toEqual([expected]);
  });
});
