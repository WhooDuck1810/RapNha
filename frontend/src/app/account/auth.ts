import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FeatureService } from '../features';

export interface Session {
  accessToken: string;
  expiresInSeconds: number;
  displayName: string;
  avatarUrl: string | null;
}

/** Đổi token sớm một chút để nó không hết hạn giữa đường. */
const EXPIRY_MARGIN_MS = 30_000;

/** Server coi phiên là đã rời đi sau 2 phút không nhận được tín hiệu. */
const HEARTBEAT_MS = 30_000;

/**
 * Access token chỉ nằm trong bộ nhớ của tab. Refresh token nằm trong cookie HttpOnly mà JavaScript không đọc
 * được, nên tải lại trang vẫn còn đăng nhập.
 */
@Injectable({ providedIn: 'root' })
export class Auth {
  static readonly LOGIN_URL = 'oauth2/authorization/google';

  private readonly http = inject(HttpClient);
  private readonly features = inject(FeatureService);

  /** null nghĩa là đang dùng với tư cách khách. */
  readonly session = signal<Session | null>(null);

  /** Server ở chế độ riêng tư mà trình duyệt này chưa đăng nhập. */
  readonly mustSignIn = computed(() => this.features.features().privateMode && !this.session());

  /** Thời điểm server sẽ tự tắt (epoch millis), null khi chưa định tắt. */
  readonly serverStopsAt = signal<number | null>(null);

  private expiresAt = 0;
  private refreshing?: Promise<void>;
  private readonly started = this.start();

  /** Access token còn hạn, hoặc undefined nếu là khách. */
  async accessToken(): Promise<string | undefined> {
    await this.started;
    if (this.session() && Date.now() > this.expiresAt - EXPIRY_MARGIN_MS) {
      await this.refresh();
    }
    return this.session()?.accessToken;
  }

  /** Các nơi gọi cùng lúc dùng chung một request, vì mỗi refresh token chỉ dùng được một lần. */
  refresh(): Promise<void> {
    this.refreshing ??= this.requestSession().finally(() => (this.refreshing = undefined));
    return this.refreshing;
  }

  async signIn(name: string, password: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('api/auth/login', { name, password }));
    await this.refresh();
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('api/me/password', { currentPassword, newPassword }));
  }

  async signOut(): Promise<void> {
    await firstValueFrom(this.http.post<void>('api/auth/logout', null));
    this.session.set(null);
  }

  async deleteAccount(): Promise<void> {
    await firstValueFrom(this.http.delete<void>('api/me'));
    // Để server xoá luôn cookie
    await this.signOut();
  }

  private async start(): Promise<void> {
    const { login, privateMode } = await this.features.loaded;
    if (login || privateMode) {
      await this.refresh();
    }
    if (privateMode) {
      setInterval(() => this.sendHeartbeat(), HEARTBEAT_MS);
    }
  }

  /** Giữ phiên khi trang đang mở. Phiên đã bị kết thúc thì interceptor đổi token và biết ngay. */
  private sendHeartbeat(): void {
    if (this.session()) {
      this.http.post<{ serverStopsAt: number | null }>('api/me/heartbeat', null).subscribe({
        next: ({ serverStopsAt }) => this.serverStopsAt.set(serverStopsAt),
        error: () => undefined,
      });
    }
  }

  private async requestSession(): Promise<void> {
    try {
      // 204 không có nội dung, tức là chưa đăng nhập
      const session = await firstValueFrom(
        this.http.post<Session | null>('api/auth/refresh', null),
      );
      this.expiresAt = Date.now() + (session?.expiresInSeconds ?? 0) * 1_000;
      this.session.set(session);
    } catch {
      // Mất mạng không có nghĩa là đã đăng xuất, nên giữ nguyên session
    }
  }
}
