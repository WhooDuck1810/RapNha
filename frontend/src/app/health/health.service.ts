import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';

interface HealthResponse {
  status: string;
  database: string;
}

export type HealthState = 'checking' | 'up' | 'database-down' | 'offline';

@Injectable({ providedIn: 'root' })
export class HealthService {
  private readonly http = inject(HttpClient);

  check(): Observable<HealthState> {
    return this.http.get<HealthResponse>('/api/health').pipe(
      map((): HealthState => 'up'),
      // Backend trả 503 khi còn sống nhưng mất kết nối database.
      catchError((error: HttpErrorResponse) =>
        of<HealthState>(error.status === 503 ? 'database-down' : 'offline'),
      ),
    );
  }
}
