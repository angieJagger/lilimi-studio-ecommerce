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
    path: '**',
    renderMode: RenderMode.Prerender,
  },
];
