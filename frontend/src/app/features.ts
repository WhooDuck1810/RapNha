import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { catchError, firstValueFrom, of } from 'rxjs';

export interface Features {
  youTubeSearch: boolean;
  /** Đăng nhập bằng Google. */
  login: boolean;
  upload: boolean;
  /** Chỉ hai tài khoản có mật khẩu dùng được app. */
  privateMode: boolean;
}

const NONE: Features = { youTubeSearch: false, login: false, upload: false, privateMode: false };

/** Những tính năng đã được cấu hình ở server. Chưa có key thì phần giao diện tương ứng được ẩn. */
@Injectable({ providedIn: 'root' })
export class FeatureService {
  readonly features = signal(NONE);

  /** Request này cũng là lúc server gửi CSRF token mà các API /api/auth cần. */
  readonly loaded = firstValueFrom(
    inject(HttpClient)
      .get<Features>('api/features')
      .pipe(catchError(() => of(NONE))),
  ).then((features) => {
    this.features.set(features);
    return features;
  });
}
