import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { RoomSocket } from './room-socket';

export interface YouTubeVideo {
  videoId: string;
  title: string;
  channel: string;
}

/** Gọi YouTube Data API thông qua backend, nên trình duyệt không bao giờ thấy API key. */
@Injectable()
export class YouTubeApiClient {
  private readonly http = inject(HttpClient);
  private readonly room = inject(RoomSocket);

  search(query: string): Observable<YouTubeVideo[]> {
    return this.http.get<YouTubeVideo[]>(this.url('search'), {
      params: { q: query },
      headers: this.headers(),
    });
  }

  /** Tên theo video id; video không có tên thì không nằm trong kết quả. */
  titles(videoIds: string[]): Observable<Record<string, string>> {
    return this.http.get<Record<string, string>>(this.url('titles'), {
      params: { ids: videoIds.join(',') },
      headers: this.headers(),
    });
  }

  private url(action: string): string {
    return `/api/rooms/${this.room.roomCode()}/youtube/${action}`;
  }

  private headers(): Record<string, string> {
    return { 'X-Member-Token': this.room.memberToken() };
  }
}
