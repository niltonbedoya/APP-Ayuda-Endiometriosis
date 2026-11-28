import { createHmac } from 'node:crypto';
import { describe, expect, it } from 'vitest';
import {
  INSTALL_TOKEN_MAX_FUTURE_SKEW_MS,
  INSTALL_TOKEN_TTL_MS,
  issueInstallToken,
  verifyInstallToken,
} from '../../src/http/index.ts';

const SECRET = 'a-test-signing-secret-of-at-least-32-chars';
const OTHER_SECRET = 'another-test-signing-secret-of-32-chars!';
const INSTALL_ID = '3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b';
/** 2026-11-28T00:00:00Z, a whole second. */
const NOW = Date.UTC(2026, 10, 28);
const DAY_MS = 24 * 60 * 60 * 1000;

function base64url(text: string): string {
  return Buffer.from(text, 'utf8').toString('base64url');
}

/** A correctly signed token over any payload, to probe what the verifier accepts after the signature. */
function signed(payload: string, secret = SECRET): string {
  return `${base64url(payload)}.${createHmac('sha256', secret).update(payload, 'utf8').digest('base64url')}`;
}

describe('install tokens', () => {
  it('issue base64url(installId:issuedAtSeconds).base64url(HMAC-SHA256) and verify back to the install id', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID, NOW + 999);
    const [payload, signature] = token.split('.');
    expect(payload).toBe(base64url(`${INSTALL_ID}:${NOW / 1000}`));
    expect(signature).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(token).toBe(signed(`${INSTALL_ID}:${NOW / 1000}`));
    await expect(verifyInstallToken(SECRET, token, NOW)).resolves.toBe(INSTALL_ID);
  });

  it('generate a random UUID install id and use the current time by default', async () => {
    const first = await issueInstallToken(SECRET);
    const second = await issueInstallToken(SECRET);
    expect(first).not.toBe(second);
    await expect(verifyInstallToken(SECRET, first)).resolves.toMatch(/^[0-9a-f-]{36}$/);
  });

  it('expire 30 days after issue', async () => {
    expect(INSTALL_TOKEN_TTL_MS).toBe(30 * DAY_MS);
    const token = await issueInstallToken(SECRET, INSTALL_ID, NOW);
    await expect(verifyInstallToken(SECRET, token, NOW + INSTALL_TOKEN_TTL_MS)).resolves.toBe(INSTALL_ID);
    await expect(verifyInstallToken(SECRET, token, NOW + INSTALL_TOKEN_TTL_MS + 1)).resolves.toBeNull();
    await expect(verifyInstallToken(SECRET, token, NOW + 365 * DAY_MS)).resolves.toBeNull();
  });

  it('tolerate at most 5 minutes of clock skew for a token issued in the future', async () => {
    expect(INSTALL_TOKEN_MAX_FUTURE_SKEW_MS).toBe(5 * 60 * 1000);
    const skewed = await issueInstallToken(SECRET, INSTALL_ID, NOW + INSTALL_TOKEN_MAX_FUTURE_SKEW_MS);
    await expect(verifyInstallToken(SECRET, skewed, NOW)).resolves.toBe(INSTALL_ID);
    const ahead = await issueInstallToken(SECRET, INSTALL_ID, NOW + INSTALL_TOKEN_MAX_FUTURE_SKEW_MS + 1000);
    await expect(verifyInstallToken(SECRET, ahead, NOW)).resolves.toBeNull();
    const farFuture = await issueInstallToken(SECRET, INSTALL_ID, NOW + 365 * DAY_MS);
    await expect(verifyInstallToken(SECRET, farFuture, NOW)).resolves.toBeNull();
  });

  it('reject a correctly signed token without an issue time (the pre-expiry format)', async () => {
    await expect(verifyInstallToken(SECRET, signed(INSTALL_ID), NOW)).resolves.toBeNull();
  });

  it.each([
    ['an empty issue time', `${INSTALL_ID}:`],
    ['a leading zero', `${INSTALL_ID}:0${NOW / 1000}`],
    ['a negative issue time', `${INSTALL_ID}:-${NOW / 1000}`],
    ['a fractional issue time', `${INSTALL_ID}:${NOW / 1000}.5`],
    ['an issue time in milliseconds', `${INSTALL_ID}:${NOW}`],
    ['a second separator', `${INSTALL_ID}:${NOW / 1000}:1`],
    ['a non-UUID install id', `not-a-uuid:${NOW / 1000}`],
  ])('reject a correctly signed payload with %s', async (_label, payload) => {
    await expect(verifyInstallToken(SECRET, signed(payload), NOW)).resolves.toBeNull();
  });

  it('reject a token signed with another secret', async () => {
    const token = await issueInstallToken(OTHER_SECRET, INSTALL_ID, NOW);
    await expect(verifyInstallToken(SECRET, token, NOW)).resolves.toBeNull();
  });

  it('reject a tampered install id, issue time or signature', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID, NOW - DAY_MS);
    const [payload = '', signature = ''] = token.split('.');
    const otherId = base64url(`00000000-0000-4000-8000-000000000000:${(NOW - DAY_MS) / 1000}`);
    await expect(verifyInstallToken(SECRET, `${otherId}.${signature}`, NOW)).resolves.toBeNull();
    // Moving the issue time forward to extend the token breaks the signature.
    const refreshed = base64url(`${INSTALL_ID}:${NOW / 1000}`);
    await expect(verifyInstallToken(SECRET, `${refreshed}.${signature}`, NOW)).resolves.toBeNull();
    const flipped = `${signature.slice(0, -2)}${signature.endsWith('AA') ? 'BA' : 'AA'}`;
    await expect(verifyInstallToken(SECRET, `${payload}.${flipped}`, NOW)).resolves.toBeNull();
  });

  it('accept only the canonical encoding of the signature', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID, NOW);
    const [payload = '', signature = ''] = token.split('.');
    // 32 bytes need 43 base64url characters; the last one has 2 unused low bits.
    const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
    const last = alphabet.indexOf(signature.at(-1) ?? '');
    for (const unusedBits of [1, 2, 3]) {
      const variant = `${signature.slice(0, -1)}${alphabet[last ^ unusedBits]}`;
      await expect(verifyInstallToken(SECRET, `${payload}.${variant}`, NOW)).resolves.toBeNull();
    }
    await expect(verifyInstallToken(SECRET, `${payload}=.${signature}`, NOW)).resolves.toBeNull();
  });

  it.each([
    ['an empty token', ''],
    ['no separator', 'abc'],
    ['three parts', 'a.b.c'],
    ['an empty signature', `${base64url(`${INSTALL_ID}:${NOW / 1000}`)}.`],
    ['non-base64url characters', `${base64url(`${INSTALL_ID}:${NOW / 1000}`)}.***`],
    ['a non-UUID install id', `${base64url('not-a-uuid')}.AAAA`],
    ['an oversized token', `${'A'.repeat(300)}.AAAA`],
  ])('reject %s', async (_label, token) => {
    await expect(verifyInstallToken(SECRET, token, NOW)).resolves.toBeNull();
  });

  it('refuse a signing secret shorter than 32 characters', async () => {
    await expect(issueInstallToken('short', INSTALL_ID)).rejects.toThrow(RangeError);
    await expect(verifyInstallToken('short', 'a.b')).rejects.toThrow(RangeError);
  });
});
