const ATTACK_MS = 250;
/** Giữ tiếng nhỏ thêm một lúc sau khi ngừng nói, để tiếng phim không lên xuống giữa các câu. */
const HOLD_MS = 1_200;
const RELEASE_MS = 1_000;

/** Tính hệ số âm lượng của phim (từ 0 đến 1): giảm nhanh khi có người nói, tăng lại từ từ. */
export class Ducker {
  private gain = 1;
  private lastSpeechAt = -Infinity;
  private lastStepAt?: number;

  /** @param duckedGain hệ số khi có người nói; bằng 1 nghĩa là không giảm */
  step(speaking: boolean, duckedGain: number, now: number): number {
    const elapsed = now - (this.lastStepAt ?? now);
    this.lastStepAt = now;
    if (speaking) {
      this.lastSpeechAt = now;
    }
    const target = now - this.lastSpeechAt <= HOLD_MS ? duckedGain : 1;
    // Quãng đường luôn là cả đoạn từ duckedGain tới 1, nên tốc độ đều dù bắt đầu từ đâu
    const range = Math.max(1 - duckedGain, 0.1);
    if (this.gain > target) {
      this.gain = Math.max(target, this.gain - (range * elapsed) / ATTACK_MS);
    } else {
      this.gain = Math.min(target, this.gain + (range * elapsed) / RELEASE_MS);
    }
    if (this.gain === 1 && !speaking) {
      // Đã xong; lần nói sau không được tính cả khoảng nghỉ ở giữa thành thời gian đã trôi qua
      this.lastStepAt = undefined;
    }
    return this.gain;
  }
}
