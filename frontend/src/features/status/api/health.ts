import { queryOptions } from '@tanstack/react-query';
import { getJson, isRecord } from '../../../shared/api/client';

type Health = 'UP' | 'DOWN';

function parseHealth(body: unknown): Health | undefined {
  if (!isRecord(body)) return undefined;
  return body.status === 'UP' || body.status === 'DOWN' ? body.status : undefined;
}

export const healthQuery = queryOptions({
  queryKey: ['health'],
  queryFn: ({ signal }) =>
    // 503 is the normal way to say DOWN, with the same body as 200.
    getJson('/api/actuator/health', { parse: parseHealth, alsoAccept: [503], signal }),
  // Show the first result at once. The page has its own button to try again.
  retry: false,
  // Without this, the check would wait silently while the browser believes it is offline.
  networkMode: 'always',
});
