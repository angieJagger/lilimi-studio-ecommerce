import { describe, expect, it } from 'vitest';
import { createContentSecurityPolicy, generateCspNonce } from './content-security-policy';

describe('generateCspNonce', () => {
  it('should generate a 32-byte Base64-encoded nonce', () => {
    const nonce = generateCspNonce();

    expect(nonce).toMatch(/^[A-Za-z0-9+/]{43}=$/);
    expect(atob(nonce)).toHaveLength(32);
  });

  it('should generate a different nonce on each call', () => {
    expect(generateCspNonce()).not.toBe(generateCspNonce());
  });
});

describe('createContentSecurityPolicy', () => {
  it('should use the generated nonce for scripts and styles', () => {
    const { nonce, policy } = createContentSecurityPolicy();

    expect(policy).toContain(`script-src 'self' 'nonce-${nonce}'`);
    expect(policy).toContain(`style-src 'self' 'nonce-${nonce}'`);
  });

  it('should generate an independent policy for each response', () => {
    const first = createContentSecurityPolicy();
    const second = createContentSecurityPolicy();

    expect(first.nonce).not.toBe(second.nonce);
    expect(second.policy).not.toContain(first.nonce);
  });

  it('should prevent unsafe script execution', () => {
    const { policy } = createContentSecurityPolicy();

    const scriptDirective = policy
      .split('; ')
      .find((directive) => directive.startsWith('script-src '));

    expect(scriptDirective).toBeDefined();
    expect(scriptDirective).not.toContain("'unsafe-inline'");
    expect(scriptDirective).not.toContain("'unsafe-eval'");
  });

  it('should allow Cloudflare Turnstile scripts and frames', () => {
    const { policy } = createContentSecurityPolicy();

    expect(policy).toContain('https://challenges.cloudflare.com');
    expect(policy).toContain('frame-src https://challenges.cloudflare.com');
  });

  it('should restrict object embedding, framing and form submissions', () => {
    const { policy } = createContentSecurityPolicy();

    expect(policy).toContain("object-src 'none'");
    expect(policy).toContain("frame-ancestors 'none'");
    expect(policy).toContain("form-action 'self'");
  });
});
