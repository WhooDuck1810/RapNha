import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';

export interface Features {
  youTubeSearch: boolean;
  login: boolean;
  upload: boolean;
}

const NONE: Features = { youTubeSearch: false, login: false, upload: false };

/** Những tính năng đã được cấu hình ở server. Chưa có key thì phần giao diện tương ứng được ẩn. */
@Injectable({ providedIn: 'root' })
export class FeatureService {
  readonly features = toSignal(
    inject(HttpClient)
      .get<Features>('/api/features')
      .pipe(catchError(() => of(NONE))),
    { initialValue: NONE },
  );
}
