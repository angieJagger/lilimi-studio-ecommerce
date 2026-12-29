import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject } from 'rxjs';
import { vi } from 'vitest';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import { AdminLayout } from './admin-layout';
import {
  AdminUnreadCountApiService,
  type AdminUnreadCounts,
} from './admin-unread-count-api.service';

describe('AdminLayout', () => {
  let fixture: ComponentFixture<AdminLayout>;
  let element: HTMLElement;
  let changes: Subject<void>;
  let responses: Subject<AdminUnreadCounts>[];

  const api = {
    getCounts: vi.fn(),
  };

  beforeEach(async () => {
    changes = new Subject<void>();
    responses = [];

    api.getCounts.mockReset();
    api.getCounts.mockImplementation(() => {
      const response = new Subject<AdminUnreadCounts>();
      responses.push(response);
      return response.asObservable();
    });

    await TestBed.configureTestingModule({
      imports: [AdminLayout, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        {
          provide: AdminUnreadCountApiService,
          useValue: {
            getCounts: api.getCounts,
            countsChanged$: changes.asObservable(),
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminLayout);
    element = fixture.nativeElement;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  function badges(): HTMLElement[] {
    return Array.from(element.querySelectorAll<HTMLElement>('.admin-navigation__badge'));
  }

  async function respond(index: number, counts: AdminUnreadCounts): Promise<void> {
    responses[index].next(counts);
    responses[index].complete();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('should fetch counts on entry and hide badges while loading', () => {
    expect(api.getCounts).toHaveBeenCalledOnce();
    expect(badges()).toHaveLength(0);
  });

  it('should display counts with accessible labels', async () => {
    await respond(0, { orders: 3, inquiries: 2 });

    expect(badges().map((badge) => badge.textContent?.trim())).toEqual(['3', '2']);

    expect(badges()[0].getAttribute('aria-label')).toBe('Nieprzeczytane zamówienia: 3');
    expect(badges()[1].getAttribute('aria-label')).toBe('Nieprzeczytane zapytania: 2');
  });

  it('should hide badges for zero counts', async () => {
    await respond(0, { orders: 0, inquiries: 0 });

    expect(badges()).toHaveLength(0);
  });

  it('should refresh counts after a read notification', async () => {
    await respond(0, { orders: 3, inquiries: 2 });

    changes.next();

    expect(api.getCounts).toHaveBeenCalledTimes(2);

    await respond(1, { orders: 0, inquiries: 1 });

    expect(badges()).toHaveLength(1);
    expect(badges()[0].textContent?.trim()).toBe('1');
    expect(badges()[0].closest('a')?.getAttribute('href')).toBe('/pl/admin/inquiries');
  });

  it('should recover after a failed request', async () => {
    await respond(0, { orders: 3, inquiries: 2 });

    changes.next();
    responses[1].error(new Error('Unavailable'));

    fixture.detectChanges();
    await fixture.whenStable();

    expect(badges()).toHaveLength(0);

    changes.next();
    await respond(2, { orders: 1, inquiries: 0 });

    expect(badges()).toHaveLength(1);
    expect(badges()[0].textContent?.trim()).toBe('1');
  });

  it('should ignore an older response after starting a newer request', async () => {
    changes.next();

    await respond(1, { orders: 1, inquiries: 0 });
    await respond(0, { orders: 9, inquiries: 9 });

    expect(badges()).toHaveLength(1);
    expect(badges()[0].textContent?.trim()).toBe('1');
  });

  it('should stop reacting after the layout is destroyed', () => {
    fixture.destroy();

    changes.next();

    expect(api.getCounts).toHaveBeenCalledOnce();
  });
});
