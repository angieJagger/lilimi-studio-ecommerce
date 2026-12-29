import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ShopModeService } from './shop-mode.service';

describe('ShopModeService', () => {
  let service: ShopModeService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(ShopModeService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('should hide the notice only when the server explicitly disables demo mode', () => {
    expect(service.demo()).toBe(true);
    http.expectOne('/api/shop/configuration').flush({ demo: false });
    expect(service.demo()).toBe(false);
    expect(TestBed.inject(ShopModeService)).toBe(service);
    http.expectNone('/api/shop/configuration');
  });

  it.each([{ demo: true }, {}, { demo: 'false' }, null])(
    'should keep the notice for demo or invalid configuration: %j', (value) => {
      http.expectOne('/api/shop/configuration').flush(value);
      expect(service.demo()).toBe(true);
    },
  );

  it('should keep the notice when the configuration cannot be loaded', () => {
    http.expectOne('/api/shop/configuration').flush({}, { status: 503, statusText: 'Unavailable' });
    expect(service.demo()).toBe(true);
  });
});
