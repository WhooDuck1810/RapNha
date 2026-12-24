import { signal } from '@angular/core';
import type Hls from 'hls.js';
import type { ErrorData, Level } from 'hls.js';
import { AUTO_QUALITY, PlayerEvents, PlayerState, Quality, VideoPlayer } from './video-player';

export interface HlsSource {
  url: string;
  title: string;
}

const MAX_RETRIES = 5;
const RETRY_DELAY_MS = 2_000;

/**
 * Video tải lên, phát bằng thẻ video. Dùng hls.js khi trình duyệt hỗ trợ MediaSource vì nó cho chọn chất lượng;
 * iPhone cũ không có thì dùng HLS có sẵn của Safari.
 */
export class HlsPlayer implements VideoPlayer {
  readonly qualities = signal<Quality[]>([]);

  private readonly video = document.createElement('video');
  private hls?: Hls;
  private videoId = '';
  private source?: HlsSource;
  private retries = 0;
  private retryTimer?: ReturnType<typeof setTimeout>;
  /** Đang muốn phát; dùng khi phải mở lại nguồn sau lỗi mạng. */
  private wantsToPlay = false;
  private destroyed = false;

  /** @param findSource hỏi server đường dẫn của video, báo lỗi nếu video không còn */
  constructor(
    private readonly frame: HTMLElement,
    private readonly events: PlayerEvents,
    private readonly findSource: (videoId: string) => Promise<HlsSource>,
  ) {
    this.video.playsInline = true;
    this.video.style.cssText = 'display: block; width: 100%; height: 100%';
    this.video.onplaying = () => {
      this.retries = 0;
      events.stateChanged('playing');
    };
    this.video.onpause = () => events.stateChanged('paused');
    this.video.onended = () => events.stateChanged('ended');
    this.video.onerror = () => this.hls || this.retry(true);
    this.video.onclick = () => events.clicked();
    frame.append(this.video);
    // Chờ constructor xong, để người gọi kịp giữ player này
    queueMicrotask(() => this.destroyed || events.ready());
  }

  get state(): PlayerState {
    if (this.video.ended) {
      return 'ended';
    }
    if (this.video.readyState < HTMLMediaElement.HAVE_FUTURE_DATA) {
      return 'buffering';
    }
    return this.video.paused ? 'paused' : 'playing';
  }

  get currentTime(): number {
    return this.video.currentTime;
  }

  get duration(): number {
    return Number.isFinite(this.video.duration) ? this.video.duration : 0;
  }

  get title(): string {
    return this.source?.title ?? '';
  }

  load(videoId: string, position: number, play: boolean): void {
    this.videoId = videoId;
    this.retries = 0;
    this.wantsToPlay = play;
    void this.open(position);
  }

  play(): void {
    this.wantsToPlay = true;
    // Bị trình duyệt chặn thì video vẫn dừng, Player sẽ thấy và mời người dùng bấm
    this.video.play().catch(() => undefined);
  }

  pause(): void {
    this.wantsToPlay = false;
    this.video.pause();
  }

  seek(position: number): void {
    this.video.currentTime = position;
  }

  setVolume(volume: number): void {
    this.video.volume = volume / 100;
  }

  setMuted(muted: boolean): void {
    this.video.muted = muted;
  }

  setQuality(id: number): void {
    if (this.hls) {
      this.hls.nextLevel = id;
    }
  }

  fullscreen(): void {
    // Phóng to khung chứa chứ không phải thẻ video, để trình duyệt không hiện nút điều khiển riêng
    if (this.frame.requestFullscreen) {
      void this.frame.requestFullscreen();
    } else {
      (this.video as { webkitEnterFullscreen?: () => void }).webkitEnterFullscreen?.();
    }
  }

  destroy(): void {
    this.destroyed = true;
    clearTimeout(this.retryTimer);
    this.close();
    this.video.remove();
  }

  private async open(position: number): Promise<void> {
    clearTimeout(this.retryTimer);
    this.close();
    const videoId = this.videoId;
    let source: HlsSource;
    try {
      source = await this.findSource(videoId);
    } catch {
      if (!this.destroyed && videoId === this.videoId) {
        this.events.failed('Video này đã bị xoá, hoặc máy chủ chưa trả lời.');
      }
      return;
    }
    const isStale = () => this.destroyed || videoId !== this.videoId;
    if (isStale()) {
      return;
    }
    this.source = source;

    if ('MediaSource' in window || 'ManagedMediaSource' in window) {
      const { default: HlsLight } = await import('hls.js/light');
      if (isStale()) {
        return;
      }
      this.hls = new HlsLight({
        startPosition: position,
        // Chế độ tự động không tải hình to hơn khung đang xem
        capLevelToPlayerSize: true,
      });
      this.hls.on(HlsLight.Events.MANIFEST_PARSED, (_, { levels }) => this.showQualities(levels));
      this.hls.on(HlsLight.Events.ERROR, (_, error) => this.onHlsError(error));
      this.hls.loadSource(source.url);
      this.hls.attachMedia(this.video);
    } else {
      this.video.src = source.url;
      this.video.onloadedmetadata = () => (this.video.currentTime = position);
    }
    if (this.wantsToPlay) {
      this.play();
    }
  }

  private close(): void {
    this.hls?.destroy();
    this.hls = undefined;
    this.qualities.set([]);
    this.video.removeAttribute('src');
  }

  private showQualities(levels: Level[]): void {
    const choices = levels.map((level, id) => ({ id, label: qualityLabel(level) })).reverse();
    this.qualities.set(
      choices.length > 1 ? [{ id: AUTO_QUALITY, label: 'Tự động' }, ...choices] : [],
    );
  }

  private onHlsError(error: ErrorData): void {
    // Lỗi nhỏ thì hls.js tự thử lại
    if (error.fatal) {
      this.retry(error.type !== 'mediaError');
    }
  }

  /** Mở lại ở đúng chỗ đang xem, ví dụ khi máy chủ khởi động lại. */
  private retry(mayBeNetwork: boolean): void {
    if (this.destroyed || !this.videoId) {
      return;
    }
    if (this.retries++ >= MAX_RETRIES) {
      this.events.failed(
        mayBeNetwork
          ? 'Mất kết nối tới máy chủ khi đang tải video.'
          : 'Trình duyệt này không phát được video.',
      );
      return;
    }
    const position = this.video.currentTime;
    clearTimeout(this.retryTimer);
    this.retryTimer = setTimeout(() => void this.open(position), RETRY_DELAY_MS);
  }
}

/** Lấy từ tên thư mục, vì với video dọc hoặc phim màn ảnh rộng thì chiều cao thật không phải 1080. */
function qualityLabel(level: Level): string {
  return /(\d+p)\/index\.m3u8/.exec(level.url[0])?.[1] ?? `${level.height}p`;
}
