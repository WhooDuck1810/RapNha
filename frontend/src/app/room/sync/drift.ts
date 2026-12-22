import { Playback } from '../room.models';

/** Lệch ít hơn mức này thì để yên, vì mỗi lần seek làm video khựng lại. */
export const DRIFT_THRESHOLD_SECONDS = 0.4;

const SAMPLES_BEFORE_SEEK = 2;
const COOLDOWN_MS = 6_000;
const MAX_LEAD_SECONDS = 1.5;

/** Vị trí mà mọi người nên đang xem tại thời điểm serverNow. */
export function expectedPosition(playback: Playback, serverNow: number): number {
  if (!playback.playing) {
    return playback.position;
  }
  return playback.position + Math.max(0, serverNow - playback.updatedAt) / 1000;
}

/**
 * Quyết định khi nào cần seek để sửa độ lệch: phải lệch nhiều mẫu liên tiếp và không seek dồn dập.
 *
 * Mỗi lần seek, YouTube mất một lúc để tải nên video chạy lại bị trễ. "lead" là độ trễ học được từ các
 * lần trước; seek tới trước một đoạn bằng lead thì khi chạy lại sẽ vừa khớp.
 */
export class DriftCorrector {
  private badSamples = 0;
  private lastSeekAt = -Infinity;
  private leadSeconds = 0;
  private learning = false;

  get lead(): number {
    return this.leadSeconds;
  }

  /** Gọi mỗi khi app load hoặc seek lúc đang phát. */
  onSeek(): void {
    this.badSamples = 0;
    this.learning = true;
  }

  /** Nhận độ lệch đo được khi video đang chạy ổn định. */
  shouldSeek(drift: number, now: number): boolean {
    if (this.learning) {
      this.learning = false;
      this.leadSeconds = Math.min(MAX_LEAD_SECONDS, Math.max(0, this.leadSeconds - drift));
    }
    if (Math.abs(drift) < DRIFT_THRESHOLD_SECONDS) {
      this.badSamples = 0;
      return false;
    }
    this.badSamples++;
    if (this.badSamples < SAMPLES_BEFORE_SEEK || now - this.lastSeekAt < COOLDOWN_MS) {
      return false;
    }
    this.lastSeekAt = now;
    return true;
  }
}
