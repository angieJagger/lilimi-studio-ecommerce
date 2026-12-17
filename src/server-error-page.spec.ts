import type { NextFunction, Request, Response } from 'express';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createServerErrorPageHandler } from './server-error-page';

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

  it('should pass the error on when the response has already started', () => {
    const startedResponse = { ...response, headersSent: true } as Response;

    handler(error, {} as Request, startedResponse, next);

    expect(next).toHaveBeenCalledWith(error);
    expect(startedResponse.sendFile).not.toHaveBeenCalled();
  });
});
