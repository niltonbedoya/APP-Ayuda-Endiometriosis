import type { Env } from './env.ts';
import { handleRequest } from './http/index.ts';

export { handleRequest, json } from './http/index.ts';

export default {
  fetch: (request: Request, env: Env): Promise<Response> => handleRequest(request, env),
} satisfies ExportedHandler<Env>;
