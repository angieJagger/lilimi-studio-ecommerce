import { routes } from './app.routes';
import { ErrorPage } from './features/errors/error-page/error-page';
import { ShopLayout } from './layout/shop-layout/shop-layout';

describe('routes', () => {
  it.each(['pl', 'en'])('should end the %s routes with the 404 page', async (language) => {
    const fallback = routes.find((route) => route.path === language)?.children?.at(-1);

    expect(fallback?.path).toBe('**');
    expect(fallback?.data).toEqual({ errorCode: 404 });
    expect(await fallback?.loadComponent?.()).toBe(ErrorPage);
  });

  it.each([
    ['pl', 403],
    ['en', 403],
    ['pl', 503],
    ['en', 503],
  ])('should have a %s %s page for adminGuard', async (language, errorCode) => {
    const errorRoute = routes
      .find((route) => route.path === language)
      ?.children?.find((route) => route.path === String(errorCode));

    expect(errorRoute?.data).toEqual({ errorCode });
    expect(typeof errorRoute?.title).toBe('function');
    expect(await errorRoute?.loadComponent?.()).toBe(ErrorPage);
  });

  it('should show the Polish 404 page for addresses without a language prefix', () => {
    const fallback = routes.at(-1);

    expect(fallback?.path).toBe('**');
    expect(fallback?.component).toBe(ShopLayout);
    expect(fallback?.data).toEqual({ language: 'pl' });
    expect(fallback?.children?.[0]?.data).toEqual({ errorCode: 404 });
  });
});
