import { describe, expect, it } from 'vitest';
import { handleRequest } from '../src/index.ts';

describe('edge gateway routing', () => {
  it('answers GET /health with ok', async () => {
    const res = await handleRequest(new Request('https://edge.test/health'), {});
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: 'ok' });
  });

  it('returns 404 json for unknown routes', async () => {
    const res = await handleRequest(new Request('https://edge.test/nope'), {});
    expect(res.status).toBe(404);
    expect(await res.json()).toEqual({ error: 'not_found' });
  });
});
