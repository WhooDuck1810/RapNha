import { Signal } from '@angular/core';

export type PlayerState = 'cued' | 'playing' | 'paused' | 'buffering' | 'ended';

export interface Quality {
  id: number;
  label: string;
}

export const AUTO_QUALITY = -1;

export interface PlayerEvents {
  ready(): void;
  stateChanged(state: PlayerState): void;
  /** Người dùng bấm vào hình. YouTube tự xử lý cú bấm nên chỉ báo qua stateChanged. */
  clicked(): void;
  /**
   * @param message hiện thẳng cho người dùng
   * @param unplayable chính video này không phát được, khác với lỗi mạng hay lỗi của trang
   */
  failed(message: string, unplayable?: boolean): void;
}

/**
 * Những gì phòng xem cần ở một player. YouTube và video tải lên mỗi bên một class, nên phần đồng bộ, giảm tiếng
 * và hàng đợi trong Player chỉ viết một lần.
 */
export interface VideoPlayer {
  readonly state: PlayerState;
  /** Tính bằng giây. */
  readonly currentTime: number;
  /** 0 khi chưa biết. */
  readonly duration: number;
  readonly title: string;
  /** Rỗng nếu người dùng không chọn được chất lượng. */
  readonly qualities: Signal<Quality[]>;

  /** Mở video ở vị trí này. Không phát thì chỉ hiện sẵn khung hình. */
  load(videoId: string, position: number, play: boolean): void;
  play(): void;
  pause(): void;
  seek(position: number): void;
  /** Từ 0 đến 100. */
  setVolume(volume: number): void;
  setMuted(muted: boolean): void;
  setQuality(id: number): void;
  fullscreen(): void;
  destroy(): void;
}
