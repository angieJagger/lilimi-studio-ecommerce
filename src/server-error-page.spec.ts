import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import type { NextFunction, Request, Response } from 'express';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createServerErrorPageHandler } from './server-error-page';

const INLINE_CSP_DIRECTIVES = [
  ['script', 'script-src'],
  ['style', 'style-src'],
] as const;

function expectMatchingCspHash(
  filePath: string,
  policy: string,
  tagName: string,
  directive: string,
): void {
  const html = readFileSync(resolve(filePath), 'utf8');
  const document = new DOMParser().parseFromString(html, 'text/html');
  const elements = document.querySelectorAll(tagName);

  expect(elements).toHaveLength(1);

  const content = elements[0].textContent ?? '';
  const hash = createHash('sha256').update(content, 'utf8').digest('base64');

  const directives = policy.split(';').map((value) => value.trim());

  expect(directives).toContain(`${directive} 'sha256-${hash}'`);
}

describe('createServerErrorPageHandler', () => {
  const handler = createServerErrorPageHandler('/app/browser/errors/500.html');
  const error = new Error('Rendering failed');

  let response: Response;
  let next: NextFunction;

  beforeEach(() => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    next = vi.fn();
    response = {
      headersSent: false,
      status: vi.fn().mockReturnThis(),
      setHeader: vi.fn().mockReturnThis(),
      sendFile: vi.fn(),
    } as unknown as Response;
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should answer with the static 500 page', () => {
    handler(error, {} as Request, response, next);

    expect(response.status).toHaveBeenCalledWith(500);
    expect(response.setHeader).toHaveBeenCalledWith('Cache-Control', 'no-store');
    expect(response.sendFile).toHaveBeenCalledWith('/app/browser/errors/500.html');
    expect(console.error).toHaveBeenCalledWith(error);
    expect(next).not.toHaveBeenCalled();
  });

  it.each(INLINE_CSP_DIRECTIVES)(
    'should match the CSP hash for the inline %s',
    (tagName, directive) => {
      handler(error, {} as Request, response, next);

      const header = vi
        .mocked(response.setHeader)
        .mock.calls.find(([name]) => name === 'Content-Security-Policy');

      expect(header).toBeDefined();

      expectMatchingCspHash('public/errors/500.html', String(header?.[1]), tagName, directive);
    },
  );

  it('should pass the error on when the response has already started', () => {
    const startedResponse = { ...response, headersSent: true } as Response;

    handler(error, {} as Request, startedResponse, next);

    expect(next).toHaveBeenCalledWith(error);
    expect(startedResponse.sendFile).not.toHaveBeenCalled();
  });
});

describe('Caddy 503 error page', () => {
  it.each(INLINE_CSP_DIRECTIVES)(
    'should match the CSP hash for the inline %s',
    (tagName, directive) => {
      const caddyfile = readFileSync(resolve('deploy/Caddyfile'), 'utf8');
      const policy = caddyfile.match(/header\s+Content-Security-Policy\s+"([^"]+)"/)?.[1];

      expect(policy).toBeDefined();

      expectMatchingCspHash('deploy/errors/503.html', policy ?? '', tagName, directive);
    },
  );
});
