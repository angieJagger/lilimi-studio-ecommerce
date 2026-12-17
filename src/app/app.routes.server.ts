import { RenderMode, ServerRoute } from '@angular/ssr';

export const serverRoutes: ServerRoute[] = [
  {
    path: 'pl',
    renderMode: RenderMode.Server,
  },
  {
    path: 'en',
    renderMode: RenderMode.Server,
  },
  {
    path: 'pl/products',
    renderMode: RenderMode.Server,
  },
  {
    path: 'en/products',
    renderMode: RenderMode.Server,
  },
  {
    path: 'pl/products/:slug',
    renderMode: RenderMode.Server,
  },
  {
    path: 'en/products/:slug',
    renderMode: RenderMode.Server,
  },
  {
    path: 'pl/admin',
    renderMode: RenderMode.Client,
  },
  {
    path: 'en/admin',
    renderMode: RenderMode.Client,
  },
  {
    path: 'pl/admin/**',
    renderMode: RenderMode.Client,
  },
  {
    path: 'en/admin/**',
    renderMode: RenderMode.Client,
  },
  {
    path: 'pl/account/**',
    renderMode: RenderMode.Client,
  },
  {
    path: 'en/account/**',
    renderMode: RenderMode.Client,
  },
  {
    path: 'pl/403',
    renderMode: RenderMode.Server,
  },
  {
    path: 'en/403',
    renderMode: RenderMode.Server,
  },
  {
    path: 'pl/503',
    renderMode: RenderMode.Server,
  },
  {
    path: 'en/503',
    renderMode: RenderMode.Server,
  },
  {
    path: '**',
    renderMode: RenderMode.Prerender,
    // Catch-all routes (the 404 page) have no addresses to prerender, so they fall back
    // to rendering on request. That lets the 404 page return a real 404 status.
    getPrerenderParams: async () => [],
  },
];
