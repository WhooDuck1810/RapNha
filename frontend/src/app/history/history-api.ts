import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface HistoryVideo {
  videoId: string;
  /** null khi YouTube không cho biết tên. */
  title: string | null;
}

export interface HistoryEntry {
  id: string;
  roomCode: string;
  roomName: string;
  joinedAt: string;
  lastSeenAt: string;
  videos: HistoryVideo[];
  companions: string[];
}

@Injectable({ providedIn: 'root' })
export class HistoryApi {
  private readonly http = inject(HttpClient);

  list(): Observable<HistoryEntry[]> {
    return this.http.get<HistoryEntry[]>('/api/me/history');
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/me/history/${id}`);
  }

  deleteAll(): Observable<void> {
    return this.http.delete<void>('/api/me/history');
  }
}
