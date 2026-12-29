import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { catchError, filter, merge, of, startWith, switchMap } from 'rxjs';
import { AdminUnreadCountApiService } from './admin-unread-count-api.service';

@Component({
  selector: 'app-admin-layout',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, TranslocoPipe],
  templateUrl: './admin-layout.html',
  styleUrl: './admin-layout.scss',
})
export class AdminLayout {
  protected readonly transloco = inject(TranslocoService);

  private readonly router = inject(Router);
  private readonly unreadApi = inject(AdminUnreadCountApiService);

  protected readonly unreadCounts = toSignal(
    merge(
      this.router.events.pipe(
        filter((event) => event instanceof NavigationEnd),
      ),
      this.unreadApi.countsChanged$,
    ).pipe(
      startWith(undefined),
      switchMap(() =>
        this.unreadApi.getCounts().pipe(
          catchError(() => of(null)),
        ),
      ),
    ),
    { initialValue: null },
  );
}
