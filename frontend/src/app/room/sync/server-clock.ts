interface Sample {
  offset: number;
  roundTrip: number;
  takenAt: number;
}

const MAX_SAMPLES = 8;
const MAX_AGE_MS = 90_000;

/**
 * Ước lượng đồng hồ server lệch bao nhiêu so với máy này. Mỗi ping/pong cho một mẫu; mẫu có
 * round-trip ngắn nhất là mẫu đáng tin nhất vì sai số tối đa bằng nửa round-trip.
 */
export class ServerClock {
  private samples: Sample[] = [];
  private offset = 0;

  constructor(private readonly localNow = () => performance.timeOrigin + performance.now()) {}

  /** Giờ của máy này, dùng làm clientTime trong ping. */
  local(): number {
    return this.localNow();
  }

  /** Giờ server ước lượng. */
  now(): number {
    return this.localNow() + this.offset;
  }

  /** Ước lượng thô từ một message một chiều, dùng cho đến khi có pong đầu tiên. */
  reset(serverTime: number): void {
    this.samples = [];
    this.offset = serverTime - this.localNow();
  }

  addPong(clientTime: number, serverTime: number): void {
    const now = this.localNow();
    const roundTrip = now - clientTime;
    this.samples = [
      ...this.samples.filter((sample) => now - sample.takenAt < MAX_AGE_MS),
      { offset: serverTime - (clientTime + roundTrip / 2), roundTrip, takenAt: now },
    ].slice(-MAX_SAMPLES);
    this.offset = this.samples.reduce((a, b) => (b.roundTrip < a.roundTrip ? b : a)).offset;
  }
}
