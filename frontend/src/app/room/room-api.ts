import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface FoundRoom {
  code: string;
  name: string;
  /** Ghế trống tiếp theo, null khi phòng đã đầy. */
  freeSeat: string | null;
  /** Phòng không có cuộc gọi trong app. */
  watchOnly: boolean;
}

export interface CreatedRoom {
  code: string;
  name: string;
  hostToken: string;
}

@Injectable({ providedIn: 'root' })
export class RoomApi {
  private readonly http = inject(HttpClient);

  create(videoUrl: string, name: string, watchOnly: boolean): Observable<CreatedRoom> {
    return this.http.post<CreatedRoom>('api/rooms', { videoUrl, name, watchOnly });
  }

  find(code: string): Observable<FoundRoom> {
    return this.http.get<FoundRoom>(`api/rooms/${encodeURIComponent(code)}`);
  }
}

/** Backend trả ProblemDetail, trong đó "detail" là câu tiếng Việt cho người dùng. */
export function apiErrorMessage(error: HttpErrorResponse): string {
  if (error.status >= 400 && error.status < 500 && typeof error.error?.detail === 'string') {
    return error.error.detail;
  }
  return 'Chưa kết nối được máy chủ. Bạn thử lại sau nhé.';
}
