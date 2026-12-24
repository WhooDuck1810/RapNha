import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Call } from '../call/call';
import { Icon } from '../icon/icon';
import { RoomSocket } from '../room-socket';
import { Member, Playback, REACTIONS } from '../room.models';
import { DRIFT_THRESHOLD_SECONDS, DriftCorrector, expectedPosition } from '../sync/drift';
import { Uploads, isUpload } from '../uploads/uploads';
import { ViewingSettings } from '../viewing-settings';
import { Ducker } from './ducker';
import { HlsPlayer } from './hls-player';
import { AUTO_QUALITY, PlayerState, Quality, VideoPlayer } from './video-player';
import { YouTubePlayer } from './youtube-player';

const TICK_MS = 500;
const DUCK_STEP_MS = 60;
const REWIND_SECONDS = 10;
/** Sau khi app ra lệnh cho player, bỏ qua event của player trong khoảng này. */
const QUIET_AFTER_COMMAND_MS = 1_000;
const QUIET_AFTER_LOAD_MS = 2_000;
const BLOCKED_AFTER_MS = 3_000;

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
  private readonly uploads = inject(Uploads);
  /** Người dùng muốn chọn clip khác. */
  readonly pickVideo = output<void>();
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

  /** Link mở clip trên YouTube, undefined với video tải lên. */
  protected readonly youTubeUrl = computed(() => {
    const videoId = this.room.playback()?.videoId;
    return videoId && !isUpload(videoId) ? `https://www.youtube.com/watch?v=${videoId}` : undefined;
  });

  /** Clip có thể chỉ bị chặn với một người, nên nói rõ ai xem được và ai không. */
  protected readonly othersNote = computed(() => {
    const failed = this.room.cannotWatch();
    const others = this.room.members().filter((m) => m.connected && m.id !== this.room.memberId());
    const names = (members: Member[]) => members.map((member) => member.nickname).join(', ');
    const watching = others.filter((member) => !failed.includes(member.id));
    const blocked = others.filter((member) => failed.includes(member.id));
    if (!this.error()) {
      return blocked.length ? `${names(blocked)} không phát được clip này trên máy của họ.` : '';
    }
    if (!failed.includes(this.room.memberId())) {
      return '';
    }
    if (watching.length) {
      return `${names(watching)} vẫn xem được.`;
    }
    if (this.room.queue().length) {
      return 'Cả phòng đều không xem được, sẽ tự sang clip tiếp theo.';
    }
    return others.length ? 'Cả phòng đều không xem được.' : '';
  });

  private readonly player = signal<VideoPlayer | undefined>(undefined);
  /** Rỗng khi người dùng không chọn được, ví dụ với YouTube. */
  protected readonly qualities = computed<Quality[]>(() => this.player()?.qualities() ?? []);
  protected readonly autoQuality = AUTO_QUALITY;
  private kind?: 'youtube' | 'upload';
  private ready = false;
  private loadedSeq = -1;
  private loadedVideoId = '';
  private hasPlayed = false;
  private quietUntil = 0;
  private waitingToPlaySince = 0;
  private corrector = new DriftCorrector();
  private readonly ducker = new Ducker();
  /** Hệ số giảm tiếng hiện tại; âm lượng người dùng chọn không bị thay đổi. */
  private duckGain = 1;
  private sentVolume = -1;
  private duckTimer?: ReturnType<typeof setInterval>;

  constructor() {
    const timer = setInterval(() => this.tick(), TICK_MS);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      clearInterval(this.duckTimer);
      this.player()?.destroy();
    });

    afterNextRender(() => {
      const playback = this.room.playback();
      if (playback) {
        this.apply(playback);
      }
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
      this.player()?.setVolume(volume);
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
    this.player()?.setMuted(muted);
  }

  protected fullscreen(): void {
    this.player()?.fullscreen();
  }

  protected setQuality(id: number): void {
    this.player()?.setQuality(id);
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

  /** Mỗi loại video một player; đổi loại thì bỏ player cũ. */
  private createPlayer(kind: 'youtube' | 'upload'): void {
    this.player()?.destroy();
    this.kind = kind;
    this.ready = false;
    this.loadedVideoId = '';
    this.error.set('');
    // Mỗi loại player có độ trễ riêng khi tua, nên học lại từ đầu
    this.corrector = new DriftCorrector();
    const frame = this.frame().nativeElement;
    const events = {
      ready: () => this.onReady(),
      stateChanged: (state: PlayerState) => this.onStateChange(state),
      clicked: () => this.room.canControl() && this.togglePlay(),
      failed: (message: string, unplayable = false) => {
        this.error.set(message);
        if (unplayable) {
          this.room.send({ type: 'videoFailed', seq: this.loadedSeq });
        }
      },
    };
    this.player.set(
      kind === 'youtube'
        ? new YouTubePlayer(frame, events)
        : new HlsPlayer(frame, events, (videoId) => this.uploads.findSource(videoId)),
    );
  }

  private onReady(): void {
    this.ready = true;
    this.sentVolume = -1;
    this.applyVolume();
    if (this.muted()) {
      this.player()?.setMuted(true);
    }
    const playback = this.room.playback();
    if (playback) {
      this.apply(playback);
    }
  }

  /** Đưa player về đúng trạng thái server vừa gửi. */
  private apply(playback: Playback): void {
    const kind = isUpload(playback.videoId) ? 'upload' : 'youtube';
    if (kind !== this.kind) {
      this.createPlayer(kind);
    }
    if (!this.ready) {
      // Player sẽ gọi lại khi sẵn sàng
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
    this.videoTitle.set('');
    this.quiet(QUIET_AFTER_LOAD_MS);
    // Video tải lên mở lần đầu chậm hơn tua nhiều, nên không học độ trễ từ lúc mở
    if (playback.playing && this.kind === 'youtube') {
      this.corrector.onSeek();
    }
    const lead = playback.playing ? this.corrector.lead : 0;
    this.player()?.load(playback.videoId, target + lead, playback.playing);
  }

  private enforce(): void {
    const playback = this.room.playback();
    const player = this.player();
    if (!player || !this.ready || !playback || this.error()) {
      return;
    }
    const state = player.state;
    const target = expectedPosition(playback, this.room.clock.now());
    const isActive = state === 'playing' || state === 'buffering';
    const isOff = Math.abs(player.currentTime - target) > DRIFT_THRESHOLD_SECONDS;
    this.quiet(QUIET_AFTER_COMMAND_MS);

    if (playback.playing) {
      if (isOff && !this.isPastEnd(target)) {
        this.seekWhilePlaying(target);
      }
      if (!isActive) {
        player.play();
      }
    } else if (isActive || state === 'paused') {
      if (isActive) {
        player.pause();
      }
      if (isOff) {
        player.seek(target);
      }
    } else if (!this.isPastEnd(target)) {
      // Với YouTube, tua khi video chưa phát sẽ tự phát, nên mở lại ở vị trí mới.
      player.load(playback.videoId, target, false);
    }
  }

  private onStateChange(state: PlayerState): void {
    const playback = this.room.playback();
    if (!playback || playback.seq !== this.loadedSeq) {
      return;
    }
    if (state === 'playing') {
      this.hasPlayed = true;
      this.needsClick.set(false);
    }
    if (state === 'ended') {
      if (playback.playing && this.room.canControl()) {
        this.room.send({ type: 'ended', seq: playback.seq });
      }
      return;
    }
    if (performance.now() < this.quietUntil) {
      return;
    }

    // Tới đây, khác với server nghĩa là người dùng bấm thẳng vào video.
    const pressedPlay = state === 'playing' && !playback.playing;
    const pressedPause =
      state === 'paused' &&
      playback.playing &&
      this.hasPlayed &&
      // Trình duyệt mobile tự dừng video khi tab bị ẩn; việc đó không nên dừng cả phòng.
      !document.hidden &&
      !this.isPastEnd((this.player()?.currentTime ?? 0) + 1);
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
    const player = this.player();
    if (!player || !this.ready || !playback || this.error()) {
      this.drift.set(null);
      return;
    }
    const now = performance.now();
    const state = player.state;
    const target = expectedPosition(playback, this.room.clock.now());
    this.duration.set(player.duration);
    this.videoTitle.set(player.title);

    if (state !== 'playing') {
      this.drift.set(null);
      this.position.set(this.isPastEnd(target) ? this.duration() : target);
    }
    if (state === 'playing' || !playback.playing) {
      this.waitingToPlaySince = 0;
    }
    if (state === 'playing' && playback.playing) {
      const drift = player.currentTime - target;
      this.drift.set(drift);
      this.position.set(player.currentTime);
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
      if (state === 'playing') {
        this.enforce();
      }
    } else if (state !== 'buffering' && state !== 'ended') {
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
    this.player()?.seek(target + this.corrector.lead);
  }

  private isPastEnd(position: number): boolean {
    const duration = this.duration();
    return duration > 0 && position >= duration;
  }

  private quiet(milliseconds: number): void {
    this.quietUntil = Math.max(this.quietUntil, performance.now() + milliseconds);
  }
}
