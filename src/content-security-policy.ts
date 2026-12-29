import { randomBytes } from 'node:crypto';

export function generateCspNonce(): string {
  return randomBytes(32).toString('base64');
}

export function createContentSecurityPolicy() {
  const nonce = generateCspNonce();

  const directives = [
    "default-src 'self'",
    `script-src 'self' 'nonce-${nonce}' https://challenges.cloudflare.com`,
    `style-src 'self' 'nonce-${nonce}'`,
    "style-src-attr 'unsafe-inline'",
    "img-src 'self' data: blob:",
    "font-src 'self' data:",
    "connect-src 'self'",
    'frame-src https://challenges.cloudflare.com',
    "object-src 'none'",
    "base-uri 'self'",
    "frame-ancestors 'none'",
    "form-action 'self'",
  ];

  return {
    nonce,
    policy: directives.join('; '),
  };
}
