import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express, { type Response as ExpressResponse } from 'express';
import { basename, join } from 'node:path';
import { secureHtmlResponse } from './html-security-response';
import { createServerErrorPageHandler } from './server-error-page';
import { getStaticAssetCacheControl } from './static-asset-cache';
import { isHtmlFilePath, isStaticAssetPath } from './static-asset-path';

const browserDistFolder = join(import.meta.dirname, '../browser');
const app = express();
const angularApp = new AngularNodeAppEngine();

function sendFileNotFound(response: ExpressResponse): void {
  response.status(404).setHeader('Cache-Control', 'no-store');
  response.type('text/plain').send('Not Found');
}

/**
 * Prevent direct access to HTML files that bypass per-response CSP processing.
 */
app.use((req, res, next) => {
  if (isHtmlFilePath(req.path)) {
    sendFileNotFound(res);
    return;
  }

  next();
});

app.use(
  express.static(browserDistFolder, {
    index: false,
    redirect: false,
    setHeaders(response, filePath) {
      response.setHeader('Cache-Control', getStaticAssetCacheControl(basename(filePath)));
    },
  }),
);

/**
 * Missing files (e.g. an old image address) get a plain 404 instead of a rendered page.
 */
app.use((req, res, next) => {
  if (isStaticAssetPath(req.path)) {
    sendFileNotFound(res);
    return;
  }

  next();
});

/**
 * Render Angular routes and apply a per-response CSP nonce to HTML documents.
 */
app.use(async (req, res, next) => {
  try {
    const response = await angularApp.handle(req);

    if (!response) {
      next();
      return;
    }

    const securedResponse = await secureHtmlResponse(response);

    await writeResponseToNodeResponse(securedResponse, res);
  } catch (error) {
    next(error);
  }
});

/**
 * Rendering errors get the static 500 page instead of Express's default error text.
 */
app.use(createServerErrorPageHandler(join(browserDistFolder, 'errors/500.html')));

/**
 * Start the server if this module is the main entry point, or it is ran via PM2.
 * The server listens on the port defined by the `PORT` environment variable, or defaults to 4000.
 */
if (isMainModule(import.meta.url) || process.env['pm_id']) {
  const port = process.env['PORT'] || 4000;
  app.listen(port, (error) => {
    if (error) {
      throw error;
    }

    console.log(`Node Express server listening on http://localhost:${port}`);
  });
}

/**
 * Request handler used by the Angular CLI (for dev-server and during build) or Firebase Cloud Functions.
 */
export const reqHandler = createNodeRequestHandler(app);
