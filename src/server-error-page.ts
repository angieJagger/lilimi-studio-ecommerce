import type { ErrorRequestHandler } from 'express';

const ERROR_PAGE_CSP = [
  "default-src 'none'",
  "script-src 'sha256-L6Ow0DMe3WQIt8DBwTwM2Zctf3KlunrVNdDZjeuoTVQ='",
  "style-src 'sha256-EjUnc4JrRh+HaRqG/R18cHfNfPuQQPB3ptaznoVpbKU='",
  "style-src-attr 'unsafe-inline'",
  'img-src data:',
  "base-uri 'none'",
  "frame-ancestors 'none'",
  "form-action 'none'",
].join('; ');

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
    response.setHeader('Content-Security-Policy', ERROR_PAGE_CSP);
    response.sendFile(errorPagePath);
  };
}
