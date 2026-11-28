import { describe, expect, it } from 'vitest';
import { issueInstallToken, verifyInstallToken } from '../../src/http/index.ts';

const SECRET = 'a-test-signing-secret-of-at-least-32-chars';
const OTHER_SECRET = 'another-test-signing-secret-of-32-chars!';
const INSTALL_ID = '3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b';

function base64url(text: string): string {
  return Buffer.from(text, 'utf8').toString('base64url');
}

describe('install tokens', () => {
  it('issue base64url(installId).base64url(HMAC-SHA256) and verify back to the install id', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID);
    const [id, signature] = token.split('.');
    expect(id).toBe(base64url(INSTALL_ID));
    expect(signature).toMatch(/^[A-Za-z0-9_-]{43}$/);
    await expect(verifyInstallToken(SECRET, token)).resolves.toBe(INSTALL_ID);
  });

  it('generate a random UUID install id by default', async () => {
    const first = await issueInstallToken(SECRET);
    const second = await issueInstallToken(SECRET);
    expect(first).not.toBe(second);
    await expect(verifyInstallToken(SECRET, first)).resolves.toMatch(/^[0-9a-f-]{36}$/);
  });

  it('reject a token signed with another secret', async () => {
    const token = await issueInstallToken(OTHER_SECRET, INSTALL_ID);
    await expect(verifyInstallToken(SECRET, token)).resolves.toBeNull();
  });

  it('reject a tampered install id or signature', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID);
    const [, signature = ''] = token.split('.');
    const otherId = base64url('00000000-0000-4000-8000-000000000000');
    await expect(verifyInstallToken(SECRET, `${otherId}.${signature}`)).resolves.toBeNull();
    const flipped = `${signature.slice(0, -2)}${signature.endsWith('AA') ? 'BA' : 'AA'}`;
    await expect(verifyInstallToken(SECRET, `${base64url(INSTALL_ID)}.${flipped}`)).resolves.toBeNull();
  });

  it('accept only the canonical encoding of the signature', async () => {
    const token = await issueInstallToken(SECRET, INSTALL_ID);
    const [id = '', signature = ''] = token.split('.');
    // 32 bytes need 43 base64url characters; the last one has 2 unused low bits.
    const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
    const last = alphabet.indexOf(signature.at(-1) ?? '');
    for (const unusedBits of [1, 2, 3]) {
      const variant = `${signature.slice(0, -1)}${alphabet[last ^ unusedBits]}`;
      await expect(verifyInstallToken(SECRET, `${id}.${variant}`)).resolves.toBeNull();
    }
    await expect(verifyInstallToken(SECRET, `${id}=.${signature}`)).resolves.toBeNull();
  });

  it.each([
    ['an empty token', ''],
    ['no separator', 'abc'],
    ['three parts', 'a.b.c'],
    ['an empty signature', `${base64url(INSTALL_ID)}.`],
    ['non-base64url characters', `${base64url(INSTALL_ID)}.***`],
    ['a non-UUID install id', `${base64url('not-a-uuid')}.AAAA`],
    ['an oversized token', `${'A'.repeat(300)}.AAAA`],
  ])('reject %s', async (_label, token) => {
    await expect(verifyInstallToken(SECRET, token)).resolves.toBeNull();
  });

  it('refuse a signing secret shorter than 32 characters', async () => {
    await expect(issueInstallToken('short', INSTALL_ID)).rejects.toThrow(RangeError);
    await expect(verifyInstallToken('short', 'a.b')).rejects.toThrow(RangeError);
  });
});
