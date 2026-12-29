import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Subject, type Observable } from 'rxjs';
import { API_BASE_URL } from '../../../core/api/api-base-url';

export interface AdminUnreadCounts {
  readonly orders: number;
  readonly inquiries: number;
}

@Injectable({
  providedIn: 'root',
})
export class AdminUnreadCountApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);
  private readonly countsChanged = new Subject<void>();

  readonly countsChanged$ = this.countsChanged.asObservable();

  notifyCountsChanged(): void {
    this.countsChanged.next();
  }

  getCounts(): Observable<AdminUnreadCounts> {
    return this.http.get<AdminUnreadCounts>(`${this.baseUrl}/admin/unread-counts`);
  }
}
