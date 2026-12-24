import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../account/auth';
import { FeatureService } from '../features';
import { HealthService, HealthState } from '../health/health.service';
import { RoomApi, apiErrorMessage } from '../room/room-api';
import { RoomStorage } from '../room/room-storage';

const HEALTH_LABELS: Record<HealthState, string> = {
  checking: 'Đang kiểm tra máy chủ…',
  up: 'Máy chủ và database đang chạy',
  'database-down': 'Máy chủ đang chạy nhưng mất kết nối database',
  offline: 'Chưa kết nối được máy chủ',
};

@Component({
  selector: 'app-home',
  imports: [RouterLink],
  templateUrl: './home.html',
  styleUrl: './home.css',
})
export class Home {
  private readonly api = inject(RoomApi);
  private readonly storage = inject(RoomStorage);
  private readonly router = inject(Router);

  protected readonly auth = inject(Auth);
  protected readonly features = inject(FeatureService).features;
  protected readonly loginUrl = Auth.LOGIN_URL;
  /** Server gắn ?dang-nhap=loi khi đăng nhập không thành công. */
  readonly loginResult = input<string>(undefined, { alias: 'dang-nhap' });

  protected readonly health = toSignal(inject(HealthService).check(), {
    initialValue: 'checking' as HealthState,
  });
  protected readonly healthLabel = computed(() => HEALTH_LABELS[this.health()]);

  /** Hàng ghế trang trí ở mép dưới. */
  protected readonly seats = Array.from({ length: 10 }, (_, i) => `A${i + 1}`);

  protected readonly busy = signal(false);
  protected readonly openError = signal('');
  protected readonly codeError = signal('');

  protected signOut(): void {
    this.auth.signOut().catch(() => this.openError.set('Chưa đăng xuất được. Bạn thử lại nhé.'));
  }

  protected openRoom(event: Event, videoUrl: string, name: string, watchOnly: boolean): void {
    event.preventDefault();
    this.busy.set(true);
    this.openError.set('');
    this.api.create(videoUrl.trim(), name.trim(), watchOnly).subscribe({
      next: (room) => {
        // Chế độ riêng tư nhận ra chủ phòng qua tài khoản, nên không cần để lại token trong trình duyệt
        if (!this.features().privateMode) {
          this.storage.saveHostToken(room.code, room.hostToken);
        }
        void this.router.navigate(['/rap', room.code]);
      },
      error: (error: HttpErrorResponse) => {
        this.busy.set(false);
        this.openError.set(apiErrorMessage(error));
      },
    });
  }

  protected enterRoom(event: Event, code: string): void {
    event.preventDefault();
    this.busy.set(true);
    this.codeError.set('');
    this.api.find(code.trim()).subscribe({
      next: (room) => void this.router.navigate(['/rap', room.code]),
      error: (error: HttpErrorResponse) => {
        this.busy.set(false);
        this.codeError.set(apiErrorMessage(error));
      },
    });
  }
}
