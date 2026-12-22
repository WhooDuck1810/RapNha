import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface CreatedRoom {
  code: string;
  name: string;
  hostToken: string;
}

@Injectable({ providedIn: 'root' })
export class RoomApi {
  private readonly http = inject(HttpClient);

  create(videoUrl: string, name: string): Observable<CreatedRoom> {
    return this.http.post<CreatedRoom>('/api/rooms', { videoUrl, name });
  }

  find(code: string): Observable<{ code: string; name: string }> {
    return this.http.get<{ code: string; name: string }>(`/api/rooms/${encodeURIComponent(code)}`);
  }
}

/** Backend trả ProblemDetail, trong đó "detail" là câu tiếng Việt cho người dùng. */
export function apiErrorMessage(error: HttpErrorResponse): string {
  if (error.status >= 400 && error.status < 500 && typeof error.error?.detail === 'string') {
    return error.error.detail;
  }
  return 'Chưa kết nối được máy chủ. Bạn thử lại sau nhé.';
}
