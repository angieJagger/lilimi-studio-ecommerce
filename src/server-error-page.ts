import type { ErrorRequestHandler } from 'express';

/**
 * Express error handler for failed server-side rendering: logs the error and answers
 * with the static 500 page (public/errors/500.html) instead of the default error text.
 */
export function createServerErrorPageHandler(errorPagePath: string): ErrorRequestHandler {
  return (error, _request, response, next) => {
    console.error(error);

    if (response.headersSent) {
      next(error);
      return;
    }

    response.status(500).setHeader('Cache-Control', 'no-store');
    response.sendFile(errorPagePath);
  };
}
