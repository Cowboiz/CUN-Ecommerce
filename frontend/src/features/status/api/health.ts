import { queryOptions } from '@tanstack/react-query';
import { getJson, isRecord } from '../../../shared/api/client';

type Health = 'UP' | 'DOWN';

/** The HTTP status and the body say the same thing. If they disagree, neither can be trusted. */
function parseHealth(body: unknown, httpStatus: number): Health | undefined {
  if (!isRecord(body)) return undefined;
  if (httpStatus === 200 && body.status === 'UP') return 'UP';
  if (httpStatus === 503 && body.status === 'DOWN') return 'DOWN';
  return undefined;
}

export const healthQuery = queryOptions({
  queryKey: ['health'],
  queryFn: ({ signal }) =>
    // 503 is the normal way to say DOWN.
    getJson('/api/actuator/health', { parse: parseHealth, alsoAccept: [503], signal }),
  // Show the first result at once. The page has its own button to try again.
  retry: false,
  // Belongs to nobody, so it stays when the session changes.
  meta: { public: true },
  // Without this, the check would wait silently while the browser believes it is offline.
  networkMode: 'always',
});
