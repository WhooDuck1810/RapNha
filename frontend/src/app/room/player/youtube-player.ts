import { signal } from '@angular/core';
import { PlayerEvents, PlayerState, Quality, VideoPlayer } from './video-player';
import { loadYouTubeApi, playerErrorMessage } from './youtube-api';

/** Số mà YouTube trả về trong getPlayerState và onStateChange. */
const STATES: Record<number, PlayerState> = {
  [-1]: 'cued',
  0: 'ended',
  1: 'playing',
  2: 'paused',
  3: 'buffering',
  5: 'cued',
};

/** Mã lỗi của riêng video: đã xoá hoặc riêng tư, không cho nhúng. */
const UNPLAYABLE = new Set([100, 101, 150]);

/** Lỗi đôi khi chỉ thoáng qua, nhất là ngay sau khi tải lại trang: mở lại một lần rồi mới báo. */
const WORTH_RETRYING = new Set([2, 5]);
const RETRY_AFTER_MS = 1000;

type TitledPlayer = { getVideoData?: () => { title?: string } };

/** Player chính thức của YouTube, chạy trong iframe. */
export class YouTubePlayer implements VideoPlayer {
  /** YouTube tự chọn chất lượng, API không cho app chọn. */
  readonly qualities = signal<Quality[]>([]).asReadonly();

  private player?: YT.Player;
  private destroyed = false;
  private lastLoad?: { videoId: string; position: number; play: boolean; retried: boolean };

  constructor(
    private readonly frame: HTMLElement,
    private readonly events: PlayerEvents,
  ) {
    loadYouTubeApi().then(
      () => this.destroyed || this.create(),
      () =>
        this.destroyed ||
        events.failed('Không tải được YouTube. Kiểm tra mạng hoặc tiện ích chặn quảng cáo.'),
    );
  }

  get state(): PlayerState {
    return STATES[this.player?.getPlayerState() ?? -1] ?? 'cued';
  }

  get currentTime(): number {
    return this.player?.getCurrentTime() ?? 0;
  }

  get duration(): number {
    return this.player?.getDuration() || 0;
  }

  get title(): string {
    // getVideoData không có trong tài liệu chính thức, nên phải chịu được khi nó biến mất.
    return (this.player as TitledPlayer | undefined)?.getVideoData?.()?.title ?? '';
  }

  load(videoId: string, position: number, play: boolean): void {
    this.lastLoad = { videoId, position, play, retried: false };
    this.open(videoId, position, play);
  }

  private open(videoId: string, position: number, play: boolean): void {
    if (play) {
      this.player?.loadVideoById({ videoId, startSeconds: position });
    } else {
      this.player?.cueVideoById({ videoId, startSeconds: position });
    }
  }

  play(): void {
    this.player?.playVideo();
  }

  pause(): void {
    this.player?.pauseVideo();
  }

  seek(position: number): void {
    this.player?.seekTo(position, true);
  }

  setVolume(volume: number): void {
    this.player?.setVolume(volume);
  }

  setMuted(muted: boolean): void {
    if (muted) {
      this.player?.mute();
    } else {
      this.player?.unMute();
    }
  }

  setQuality(): void {
    // Không có gì để chọn, xem qualities
  }

  fullscreen(): void {
    void this.player?.getIframe().requestFullscreen();
  }

  destroy(): void {
    this.destroyed = true;
    this.player?.destroy();
    this.frame.replaceChildren();
  }

  private onError(code: number): void {
    const load = this.lastLoad;
    if (load && !load.retried && WORTH_RETRYING.has(code)) {
      load.retried = true;
      setTimeout(() => {
        // Trong lúc chờ có thể đã đổi sang video khác
        if (!this.destroyed && this.lastLoad === load) {
          this.open(load.videoId, load.position, load.play);
        }
      }, RETRY_AFTER_MS);
      return;
    }
    this.events.failed(playerErrorMessage(code), UNPLAYABLE.has(code) || WORTH_RETRYING.has(code));
  }

  private create(): void {
    // API thay phần tử này bằng iframe, nên tạo riêng để Angular không quản lý nó.
    const target = document.createElement('div');
    this.frame.append(target);
    this.player = new YT.Player(target, {
      width: '100%',
      height: '100%',
      playerVars: {
        // Nút điều khiển của app nằm dưới video, nên mọi thao tác tua đều đi qua server.
        controls: 0,
        disablekb: 1,
        playsinline: 1,
        rel: 0,
        origin: location.origin,
      },
      events: {
        onReady: () => this.destroyed || this.events.ready(),
        onStateChange: (event) =>
          this.destroyed || this.events.stateChanged(STATES[event.data] ?? 'cued'),
        onError: (event) => this.destroyed || this.onError(event.data),
      },
    });
  }
}
