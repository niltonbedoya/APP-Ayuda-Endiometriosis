import type { Env } from './env.ts';

const JSON_HEADERS = { 'content-type': 'application/json; charset=utf-8' } as const;

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: JSON_HEADERS });
}

export async function handleRequest(request: Request, _env: Env): Promise<Response> {
  const url = new URL(request.url);
  if (request.method === 'GET' && url.pathname === '/health') {
    return json({ status: 'ok' });
  }
  return json({ error: 'not_found' }, 404);
}

export default {
  fetch: (request: Request, env: Env): Promise<Response> => handleRequest(request, env),
} satisfies ExportedHandler<Env>;
