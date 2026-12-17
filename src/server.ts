import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express from 'express';
import { basename, join } from 'node:path';
import { createServerErrorPageHandler } from './server-error-page';
import { getStaticAssetCacheControl } from './static-asset-cache';
import { isStaticAssetPath } from './static-asset-path';

const browserDistFolder = join(import.meta.dirname, '../browser');
const app = express();
const angularApp = new AngularNodeAppEngine();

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
    res.status(404).setHeader('Cache-Control', 'no-store');
    res.type('text/plain').send('Not Found');
    return;
  }

  next();
});

/**
 * Handle all other requests by rendering the Angular application.
 */
app.use((req, res, next) => {
  angularApp
    .handle(req)
    .then((response) => (response ? writeResponseToNodeResponse(response, res) : next()))
    .catch(next);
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
