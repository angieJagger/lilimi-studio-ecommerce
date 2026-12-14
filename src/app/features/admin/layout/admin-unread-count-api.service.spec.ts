import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from '../../../core/api/api-base-url';
import { AdminUnreadCountApiService } from './admin-unread-count-api.service';

describe('AdminUnreadCountApiService', () => {
  let service: AdminUnreadCountApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: '/api' },
      ],
    });

    service = TestBed.inject(AdminUnreadCountApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  it('should fetch both unread counts', () => {
    const received = vi.fn();

    service.getCounts().subscribe(received);

    const request = http.expectOne('/api/admin/unread-counts');
    expect(request.request.method).toBe('GET');

    request.flush({ orders: 3, inquiries: 2 });

    expect(received).toHaveBeenCalledExactlyOnceWith({
      orders: 3,
      inquiries: 2,
    });
  });

  it('should preserve zero counts', () => {
    const received = vi.fn();

    service.getCounts().subscribe(received);

    http.expectOne('/api/admin/unread-counts').flush({
      orders: 0,
      inquiries: 0,
    });

    expect(received).toHaveBeenCalledExactlyOnceWith({
      orders: 0,
      inquiries: 0,
    });
  });

  it('should propagate a failed request instead of reporting zero counts', () => {
    const received = vi.fn();
    const failed = vi.fn();

    service.getCounts().subscribe({
      next: received,
      error: failed,
    });

    http
      .expectOne('/api/admin/unread-counts')
      .flush({ message: 'Unavailable' }, { status: 503, statusText: 'Service Unavailable' });

    expect(received).not.toHaveBeenCalled();
    expect(failed).toHaveBeenCalledOnce();
    expect(failed.mock.calls[0][0]).toBeInstanceOf(HttpErrorResponse);
    expect(failed.mock.calls[0][0].status).toBe(503);
  });
});
