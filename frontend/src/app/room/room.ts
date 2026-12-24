import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { Call } from './call/call';
import { CallPanel } from './call/call-panel';
import { MediaSettings } from './call/media-settings';
import { Lobby } from './lobby/lobby';
import { Player } from './player/player';
import { FoundRoom, RoomApi, apiErrorMessage } from './room-api';
import { RoomSocket } from './room-socket';
import { RoomStorage } from './room-storage';
import { Seats } from './seats/seats';
import { SidePanel } from './side-panel/side-panel';
import { Uploads } from './uploads/uploads';

@Component({
  selector: 'app-room',
  imports: [CallPanel, Lobby, Player, RouterLink, Seats, SidePanel],
  // Mỗi trang phòng có kết nối riêng, tự đóng khi rời trang.
  providers: [RoomSocket, Call, Uploads],
  templateUrl: './room.html',
  styleUrl: './room.css',
})
export class RoomPage {
  /** Lấy từ URL /rap/:code */
  readonly code = input.required<string>();

  protected readonly room = inject(RoomSocket);
  private readonly call = inject(Call);
  private readonly settings = inject(MediaSettings);
  private readonly api = inject(RoomApi);
  private readonly storage = inject(RoomStorage);
  private readonly router = inject(Router);

  protected readonly roomCode = computed(() => this.code().toUpperCase());
  protected readonly found = signal<FoundRoom | null>(null);
  protected readonly lookupError = signal('');
  protected readonly nickname = this.storage.lastNickname();
  protected readonly copyLabel = signal('Bấm để chép mã');

  protected readonly entered = computed(() =>
    ['joined', 'reconnecting'].includes(this.room.status()),
  );

  constructor() {
    effect(() => {
      const code = this.roomCode();
      untracked(() => this.open(code));
    });

    // Đã bật mic hoặc camera ở màn hình vào ghế thì vào luôn cuộc gọi.
    let first = true;
    effect(() => {
      if (first && this.room.status() === 'joined') {
        first = false;
        untracked(() => {
          if (this.settings.startWithMic() || this.settings.startWithCamera()) {
            void this.call.join();
          }
        });
      }
    });
  }

  protected join(nickname: string): void {
    this.room.join(this.roomCode(), nickname);
  }

  protected leave(): void {
    this.call.leave();
    this.room.leave();
    void this.router.navigate(['/']);
  }

  protected async copyCode(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.roomCode());
      this.copyLabel.set('Đã chép mã');
    } catch {
      this.copyLabel.set('Không chép được, bạn chép tay nhé');
    }
    setTimeout(() => this.copyLabel.set('Bấm để chép mã'), 2_500);
  }

  private open(code: string): void {
    this.settings.startWithMic.set(false);
    this.settings.startWithCamera.set(false);
    // Tải lại trang: vào thẳng ghế cũ, không hỏi tên nữa.
    const seat = this.storage.seat(code);
    if (seat) {
      this.room.join(code, seat.nickname);
      return;
    }
    this.api.find(code).subscribe({
      next: (found) => this.found.set(found),
      error: (error: HttpErrorResponse) => this.lookupError.set(apiErrorMessage(error)),
    });
  }
}
