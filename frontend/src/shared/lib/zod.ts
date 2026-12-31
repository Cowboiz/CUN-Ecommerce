import * as z from 'zod/mini';

// Zod would try "new Function" to become faster. Our Content Security Policy forbids that, and the browser would report it.
z.config({ jitless: true });

export { z };
