import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Call } from '../call/call';
import { Icon } from '../icon/icon';
import { RoomSocket } from '../room-socket';
import { Playback, REACTIONS } from '../room.models';
import { DRIFT_THRESHOLD_SECONDS, DriftCorrector, expectedPosition } from '../sync/drift';
import { ViewingSettings } from '../viewing-settings';
import { Ducker } from './ducker';
import { PlayerState, loadYouTubeApi, playerErrorMessage } from './youtube-api';

const TICK_MS = 500;
const DUCK_STEP_MS = 60;
const REWIND_SECONDS = 10;
/** Sau khi app ra lệnh cho player, bỏ qua event của player trong khoảng này. */
const QUIET_AFTER_COMMAND_MS = 1_000;
const QUIET_AFTER_LOAD_MS = 2_000;
const BLOCKED_AFTER_MS = 3_000;

type TitledPlayer = { getVideoData?: () => { title?: string } };

/**
 * Player luôn chạy theo trạng thái của server. Để không tạo vòng lặp (nhận lệnh -> player phát event ->
 * gửi lại lệnh), chỉ gửi lệnh khi player khác với trạng thái server VÀ app không vừa điều khiển nó.
 */
@Component({
  selector: 'app-player',
  imports: [Icon],
  templateUrl: './player.html',
  styleUrl: './player.css',
})
export class Player {
  protected readonly room = inject(RoomSocket);
  private readonly call = inject(Call);
  private readonly viewing = inject(ViewingSettings);
  protected readonly reactionChoices = REACTIONS;

  private readonly frame = viewChild.required<ElementRef<HTMLElement>>('frame');

  protected readonly position = signal(0);
  protected readonly duration = signal(0);
  /** Độ lệch so với server, tính bằng giây; null khi không phát. */
  protected readonly drift = signal<number | null>(null);
  protected readonly dragging = signal<number | null>(null);
  protected readonly needsClick = signal(false);
  protected readonly error = signal('');
  protected readonly volume = signal(100);
  protected readonly muted = signal(false);
  protected readonly videoTitle = signal('');

  protected readonly playing = computed(() => this.room.playback()?.playing ?? false);
  protected readonly shownPosition = computed(() => this.dragging() ?? this.position());
  /** Dòng nhỏ cạnh tên video: lỗi hoặc thông báo trước, sau đó tới trạng thái đồng bộ. */
  protected readonly syncStatus = computed(() => {
    if (this.room.status() === 'reconnecting') {
      return 'Mất kết nối, đang nối lại…';
    }
    if (this.room.notice()) {
      return this.room.notice();
    }
    if (this.error()) {
      return 'Không phát được';
    }
    const drift = this.drift();
    if (drift === null) {
      return this.playing() ? 'Đang tải' : 'Đang dừng';
    }
    return Math.abs(drift) < DRIFT_THRESHOLD_SECONDS
      ? `Đã khớp, lệch ${Math.abs(drift).toFixed(1).replace('.', ',')} giây`
      : 'Đang chỉnh cho khớp';
  });

  private player?: YT.Player;
  private ready = false;
  private loadedSeq = -1;
  private loadedVideoId = '';
  private hasPlayed = false;
  private quietUntil = 0;
  private waitingToPlaySince = 0;
  private readonly corrector = new DriftCorrector();
  private readonly ducker = new Ducker();
  /** Hệ số giảm tiếng hiện tại; âm lượng người dùng chọn không bị thay đổi. */
  private duckGain = 1;
  private sentVolume = -1;
  private duckTimer?: ReturnType<typeof setInterval>;

  constructor() {
    const timer = setInterval(() => this.tick(), TICK_MS);
    let destroyed = false;
    inject(DestroyRef).onDestroy(() => {
      destroyed = true;
      clearInterval(timer);
      clearInterval(this.duckTimer);
      this.player?.destroy();
    });

    afterNextRender(() => {
      loadYouTubeApi().then(
        () => destroyed || this.createPlayer(),
        () => this.error.set('Không tải được YouTube. Kiểm tra mạng hoặc tiện ích chặn quảng cáo.'),
      );
    });

    effect(() => {
      this.call.othersSpeaking();
      this.viewing.duckedGain();
      untracked(() => this.startDucking());
    });

    effect(() => {
      const playback = this.room.playback();
      if (playback) {
        untracked(() => this.apply(playback));
      }
    });
  }

  /** Chạy tới khi tiếng phim đã trở lại như cũ rồi dừng, để không tốn CPU lúc không ai nói. */
  private startDucking(): void {
    this.duckTimer ??= setInterval(() => {
      const speaking = this.call.othersSpeaking();
      const target = this.viewing.duckedGain();
      this.duckGain = this.ducker.step(speaking, target, performance.now());
      this.applyVolume();
      if (!speaking && this.duckGain === 1) {
        clearInterval(this.duckTimer);
        this.duckTimer = undefined;
      }
    }, DUCK_STEP_MS);
  }

  private applyVolume(): void {
    const volume = Math.round(this.volume() * this.duckGain);
    if (this.ready && volume !== this.sentVolume) {
      this.sentVolume = volume;
      this.player?.setVolume(volume);
    }
  }

  // --- Nút bấm của người dùng ---

  protected togglePlay(): void {
    const playback = this.room.playback();
    if (playback) {
      this.room.send({ type: playback.playing ? 'pause' : 'play', seq: playback.seq });
    }
  }

  protected seekTo(position: number): void {
    const playback = this.room.playback();
    this.dragging.set(null);
    if (playback) {
      this.position.set(position);
      this.room.send({ type: 'seek', seq: playback.seq, position });
    }
  }

  protected rewind(): void {
    this.seekTo(Math.max(0, this.position() - REWIND_SECONDS));
  }

  protected next(): void {
    const playback = this.room.playback();
    if (playback) {
      this.room.send({ type: 'next', seq: playback.seq });
    }
  }

  protected setVolume(volume: number): void {
    this.volume.set(volume);
    this.applyVolume();
    this.setMuted(volume === 0);
  }

  protected setMuted(muted: boolean): void {
    this.muted.set(muted);
    if (muted) {
      this.player?.mute();
    } else {
      this.player?.unMute();
    }
  }

  protected fullscreen(): void {
    void this.player?.getIframe().requestFullscreen();
  }

  /** Cú click này cho trình duyệt phép phát video có tiếng. */
  protected startAfterClick(): void {
    this.needsClick.set(false);
    this.waitingToPlaySince = 0;
    this.enforce();
  }

  protected formatTime(seconds: number): string {
    const total = Math.floor(seconds);
    const hours = Math.floor(total / 3600);
    const minutes = Math.floor((total % 3600) / 60);
    const rest = String(total % 60).padStart(2, '0');
    return hours > 0
      ? `${hours}:${String(minutes).padStart(2, '0')}:${rest}`
      : `${minutes}:${rest}`;
  }

  // --- Player ---

  private createPlayer(): void {
    // API thay phần tử này bằng iframe, nên tạo riêng để Angular không quản lý nó.
    const target = document.createElement('div');
    this.frame().nativeElement.append(target);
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
        onReady: () => {
          this.ready = true;
          this.applyVolume();
          const playback = this.room.playback();
          if (playback) {
            this.apply(playback);
          }
        },
        onStateChange: (event) => this.onStateChange(event.data),
        onError: (event) => this.error.set(playerErrorMessage(event.data)),
      },
    });
  }

  /** Đưa player về đúng trạng thái server vừa gửi. */
  private apply(playback: Playback): void {
    if (!this.player || !this.ready) {
      return;
    }
    // So cả videoId, vì seq bắt đầu lại từ 1 khi server khởi động lại.
    if (playback.seq !== this.loadedSeq || playback.videoId !== this.loadedVideoId) {
      this.load(playback);
    } else {
      this.enforce();
    }
  }

  private load(playback: Playback): void {
    const target = expectedPosition(playback, this.room.clock.now());
    this.loadedSeq = playback.seq;
    this.loadedVideoId = playback.videoId;
    this.hasPlayed = false;
    this.waitingToPlaySince = 0;
    this.error.set('');
    this.needsClick.set(false);
    this.duration.set(0);
    this.quiet(QUIET_AFTER_LOAD_MS);
    if (playback.playing) {
      this.corrector.onSeek();
      this.player?.loadVideoById({
        videoId: playback.videoId,
        startSeconds: target + this.corrector.lead,
      });
    } else {
      this.player?.cueVideoById({ videoId: playback.videoId, startSeconds: target });
    }
  }

  private enforce(): void {
    const playback = this.room.playback();
    if (!this.player || !this.ready || !playback || this.error()) {
      return;
    }
    const state = this.player.getPlayerState();
    const target = expectedPosition(playback, this.room.clock.now());
    const isActive = state === PlayerState.playing || state === PlayerState.buffering;
    const isOff = Math.abs((this.player.getCurrentTime() ?? 0) - target) > DRIFT_THRESHOLD_SECONDS;
    this.quiet(QUIET_AFTER_COMMAND_MS);

    if (playback.playing) {
      if (isOff && !this.isPastEnd(target)) {
        this.seekWhilePlaying(target);
      }
      if (!isActive) {
        this.player.playVideo();
      }
    } else if (isActive || state === PlayerState.paused) {
      if (isActive) {
        this.player.pauseVideo();
      }
      if (isOff) {
        this.player.seekTo(target, true);
      }
    } else if (state === PlayerState.cued || state === PlayerState.ended) {
      // seekTo khi video chưa phát sẽ tự phát, nên cue lại ở vị trí mới.
      if (!this.isPastEnd(target)) {
        this.player.cueVideoById({ videoId: playback.videoId, startSeconds: target });
      }
    }
  }

  private onStateChange(state: number): void {
    const playback = this.room.playback();
    if (!playback || playback.seq !== this.loadedSeq) {
      return;
    }
    if (state === PlayerState.playing) {
      this.hasPlayed = true;
      this.needsClick.set(false);
    }
    if (state === PlayerState.ended) {
      if (playback.playing && this.room.canControl()) {
        this.room.send({ type: 'ended', seq: playback.seq });
      }
      return;
    }
    if (performance.now() < this.quietUntil) {
      return;
    }

    // Tới đây, khác với server nghĩa là người dùng bấm thẳng vào video.
    const pressedPlay = state === PlayerState.playing && !playback.playing;
    const pressedPause =
      state === PlayerState.paused &&
      playback.playing &&
      this.hasPlayed &&
      // Trình duyệt mobile tự dừng video khi tab bị ẩn; việc đó không nên dừng cả phòng.
      !document.hidden &&
      !this.isPastEnd((this.player?.getCurrentTime() ?? 0) + 1);
    if (!pressedPlay && !pressedPause) {
      return;
    }
    if (this.room.canControl()) {
      this.quiet(QUIET_AFTER_COMMAND_MS);
      this.room.send({ type: pressedPlay ? 'play' : 'pause', seq: playback.seq });
    } else {
      this.enforce();
    }
  }

  /** Cập nhật thanh thời gian và sửa độ lệch dần xuất hiện, ví dụ sau buffering hoặc quảng cáo. */
  private tick(): void {
    const playback = this.room.playback();
    if (!this.player || !this.ready || !playback || this.error()) {
      this.drift.set(null);
      return;
    }
    const now = performance.now();
    const state = this.player.getPlayerState();
    const target = expectedPosition(playback, this.room.clock.now());
    this.duration.set(this.player.getDuration() || 0);
    // getVideoData không có trong tài liệu chính thức, nên phải chịu được khi nó biến mất.
    this.videoTitle.set((this.player as TitledPlayer).getVideoData?.()?.title ?? '');

    if (state !== PlayerState.playing) {
      this.drift.set(null);
      this.position.set(this.isPastEnd(target) ? this.duration() : target);
    }
    if (state === PlayerState.playing || !playback.playing) {
      this.waitingToPlaySince = 0;
    }
    if (state === PlayerState.playing && playback.playing) {
      const drift = this.player.getCurrentTime() - target;
      this.drift.set(drift);
      this.position.set(this.player.getCurrentTime());
      if (
        now >= this.quietUntil &&
        !this.isPastEnd(target) &&
        this.corrector.shouldSeek(drift, now)
      ) {
        this.quiet(QUIET_AFTER_COMMAND_MS);
        this.seekWhilePlaying(target);
      }
      return;
    }
    if (now < this.quietUntil) {
      return;
    }

    if (!playback.playing) {
      if (state === PlayerState.playing) {
        this.enforce();
      }
    } else if (state !== PlayerState.buffering && state !== PlayerState.ended) {
      this.waitingToPlaySince ||= now;
      if (now - this.waitingToPlaySince > BLOCKED_AFTER_MS) {
        this.needsClick.set(true);
      } else {
        this.enforce();
      }
    }
  }

  private seekWhilePlaying(target: number): void {
    this.corrector.onSeek();
    this.player?.seekTo(target + this.corrector.lead, true);
  }

  private isPastEnd(position: number): boolean {
    const duration = this.duration();
    return duration > 0 && position >= duration;
  }

  private quiet(milliseconds: number): void {
    this.quietUntil = Math.max(this.quietUntil, performance.now() + milliseconds);
  }
}
