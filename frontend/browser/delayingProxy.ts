import { createServer, request as forward } from 'node:http';
import type { AddressInfo } from 'node:net';

interface Hold {
  method: string;
  path: string;
  /** Stop the request before the server has seen it, or its answer after the server has done the work. */
  part: 'request' | 'answer';
  step: () => Promise<void>;
}

/**
 * Stands between the browser and the site, and stops one request where a test says so. Outside of the application: neither the
 * page nor the server knows of it, so the product needs no switch for tests. Playwright could also stop requests, but then it
 * would hand the cookies of an answer to the browser at another moment than a network does.
 */
export async function startDelayingProxy(target: string) {
  const { hostname, port } = new URL(target);
  const holds: Hold[] = [];
  /** Requests to the API in the order in which they went on to the server. Without bodies, queries and cookies. */
  const log: string[] = [];

  const server = createServer((incoming, outgoing) => {
    const method = incoming.method ?? '';
    const path = new URL(incoming.url ?? '/', target).pathname;
    const index = holds.findIndex((hold) => hold.method === method && hold.path === path);
    const hold = index < 0 ? undefined : holds.splice(index, 1)[0];

    void (async () => {
      if (hold?.part === 'request') await hold.step();
      if (path.startsWith('/api/')) log.push(`${method} ${path}`);
      const onward = forward(
        { hostname, port, method, path: incoming.url, headers: incoming.headers },
        (answer) => {
          void (async () => {
            if (hold?.part === 'answer') await hold.step();
            outgoing.writeHead(answer.statusCode ?? 502, answer.rawHeaders);
            answer.pipe(outgoing);
          })();
        },
      );
      onward.on('error', () => outgoing.destroy());
      incoming.pipe(onward);
    })();
  });
  await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));

  return {
    url: `http://localhost:${(server.address() as AddressInfo).port.toString()}`,
    log,
    /** For the next such request only. `arrived` ends when it has stopped, and `release` lets it go on. */
    hold(part: Hold['part'], method: string, path: string) {
      const arrived = Promise.withResolvers<undefined>();
      const released = Promise.withResolvers<undefined>();
      holds.push({
        method,
        path,
        part,
        step: async () => {
          arrived.resolve(undefined);
          await released.promise;
        },
      });
      return {
        arrived: arrived.promise,
        release: () => {
          released.resolve(undefined);
        },
      };
    },
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}
