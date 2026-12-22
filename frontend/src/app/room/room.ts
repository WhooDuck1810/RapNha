import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Player } from './player/player';
import { RoomApi, apiErrorMessage } from './room-api';
import { RoomSocket } from './room-socket';
import { RoomStorage } from './room-storage';
import { Seats } from './seats/seats';
import { SidePanel } from './side-panel/side-panel';

@Component({
  selector: 'app-room',
  imports: [Player, RouterLink, Seats, SidePanel],
  // Mỗi trang phòng có kết nối riêng, tự đóng khi rời trang.
  providers: [RoomSocket],
  templateUrl: './room.html',
  styleUrl: './room.css',
})
export class RoomPage {
  /** Lấy từ URL /rap/:code */
  readonly code = input.required<string>();

  protected readonly room = inject(RoomSocket);
  private readonly api = inject(RoomApi);
  private readonly storage = inject(RoomStorage);

  protected readonly roomCode = computed(() => this.code().toUpperCase());
  protected readonly lookupName = signal('');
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
  }

  protected join(event: Event, nickname: string): void {
    event.preventDefault();
    if (nickname.trim()) {
      this.room.join(this.roomCode(), nickname.trim());
    }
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
    // Tải lại trang: vào thẳng ghế cũ, không hỏi tên nữa.
    const seat = this.storage.seat(code);
    if (seat) {
      this.room.join(code, seat.nickname);
      return;
    }
    this.api.find(code).subscribe({
      next: (found) => this.lookupName.set(found.name),
      error: (error: HttpErrorResponse) => this.lookupError.set(apiErrorMessage(error)),
    });
  }
}
