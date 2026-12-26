import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import {
  createProductCatalogMock,
  provideProductCatalogTesting,
} from '../../testing/product-catalog-testing';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';
import { ProductCatalogService } from '../products/product-catalog.service';
import { Home } from './home';

describe('Home', () => {
  let component: Home;
  let fixture: ComponentFixture<Home>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Home, getTranslocoTestingModule()],
      providers: [provideRouter([]), provideProductCatalogTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(Home);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  for (const language of ['pl', 'en'] as const) {
    it(`should link all four ${language} cards to their service sections`, async () => {
      TestBed.inject(TranslocoService).setActiveLang(language);
      fixture.detectChanges();
      await fixture.whenStable();

      const cards = Array.from(
        fixture.nativeElement.querySelectorAll('a.offer-card'),
      ) as HTMLAnchorElement[];
      const sections = ['websites', 'stores', 'automation', 'maintenance'];
      expect(cards.map((card) => card.getAttribute('href'))).toEqual(
        sections.map((section) => `/${language}/services#service-${section}`),
      );
      for (const card of cards) {
        expect(card.querySelector('a')).toBeNull();
        for (const selector of ['h3', 'p', '.offer-card__action']) {
          const text = card.querySelector(selector)?.textContent?.trim();
          expect(text).toBeTruthy();
          expect(text).not.toContain('studioServices.');
        }
      }
    });
  }

  it('should hide the translated decorative previews from assistive technology', async () => {
    const element = fixture.nativeElement as HTMLElement;

    for (const language of ['pl', 'en'] as const) {
      TestBed.inject(TranslocoService).setActiveLang(language);
      fixture.detectChanges();
      await fixture.whenStable();

      const previews = Array.from(element.querySelectorAll('.offer-card__preview'));

      expect(previews).toHaveLength(4);
      for (const preview of previews) {
        expect(preview.getAttribute('aria-hidden')).toBe('true');
        expect(preview.textContent?.trim()).toBeTruthy();
        expect(preview.textContent).not.toMatch(/studioServices\.|home\.hero\./);
      }
      expect(element.querySelectorAll('.offer-status')).toHaveLength(7);
    }
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should refresh a previously loaded catalog when returning to the home page', () => {
    const catalog = TestBed.inject(ProductCatalogService) as unknown as ReturnType<
      typeof createProductCatalogMock
    >;
    expect(catalog.reload).toHaveBeenCalledTimes(1);
  });

  it('should pass the featured product primary image to its card', async () => {
    const catalog = TestBed.inject(ProductCatalogService) as unknown as ReturnType<
      typeof createProductCatalogMock
    >;
    catalog.state.set({
      status: 'ready',
      products: catalog
        .products()
        .map((product) =>
          product.id === 'pattern-001'
            ? {
                ...product,
                images: [
                  {
                    id: 'dragon-photo',
                    width: 700,
                    height: 600,
                    primaryImage: true,
                    alt: { pl: 'Smok', en: 'Dragon' },
                    version: 3,
                  },
                ],
              }
            : product,
        ),
    });
    await fixture.whenStable();
    const image = fixture.nativeElement.querySelector('app-product-card img') as HTMLImageElement;
    expect(image.getAttribute('src')).toBe(
      '/api/products/forest-dragon/images/dragon-photo/content?v=3',
    );
    expect(image.alt).toBe('Smok');
  });
});
