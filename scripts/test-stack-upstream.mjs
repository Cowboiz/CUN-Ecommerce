// Stands in for the backend in scripts/test-stack.ps1, for answers that the real one must never give. Never part of an image.
import { createServer } from 'node:http';

const json = { 'Content-Type': 'application/json', 'X-Request-ID': 'upstream-1' };
const cut = (response) => setTimeout(() => response.destroy(), 100);
let posts = 0;

createServer((request, response) => {
  const [, , name, value] = request.url.split(/[/?]/);
  switch (name) {
    case 'echo':
      response.writeHead(200, { ...json, 'Set-Cookie': 'XSRF-TOKEN=example; Path=/', 'Cache-Control': 'no-store' });
      response.end(JSON.stringify({ url: request.url, headers: request.headers }));
      break;
    case 'problem':
      response.writeHead(Number(value), { ...json, 'Content-Type': 'application/problem+json' });
      response.end(JSON.stringify({ status: Number(value), code: 'EXAMPLE', requestId: 'upstream-1' }));
      break;
    // What arrives is valid JSON, so only the broken connection can show that something is missing.
    case 'cut-length':
      response.writeHead(200, { ...json, 'Content-Length': '100' });
      response.write('{"status":"UP"}', () => cut(response));
      break;
    case 'cut-chunked':
      response.writeHead(200, json);
      response.write('{"status":"UP"}', () => cut(response));
      break;
    // More than the buffers of nginx.
    case 'cut-large':
      response.writeHead(200, json);
      response.write(`"${'x'.repeat(1_000_000)}"`, () => cut(response));
      break;
    case 'refuse':
      if (request.method === 'POST') posts += 1;
      request.socket.destroy();
      break;
    case 'posts':
      response.writeHead(200, json);
      response.end(String(posts));
      break;
    default:
      response.writeHead(200, json);
      response.end('{"status":"UP"}');
  }
}).listen(8080);
