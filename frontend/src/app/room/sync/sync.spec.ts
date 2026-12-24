import { Playback } from '../room.models';
import { DriftCorrector, expectedPosition } from './drift';
import { ServerClock } from './server-clock';

describe('expectedPosition', () => {
  const playback: Playback = {
    videoId: 'M7lc1UVf-VE',
    seq: 1,
    position: 10,
    playing: true,
    updatedAt: 1_000,
  };

  it('cộng thời gian đã trôi qua khi đang phát', () => {
    expect(expectedPosition(playback, 3_500)).toBe(12.5);
  });

  it('đứng yên khi tạm dừng và không lùi trước updatedAt', () => {
    expect(expectedPosition({ ...playback, playing: false }, 9_000)).toBe(10);
    expect(expectedPosition(playback, 500)).toBe(10);
  });
});

describe('DriftCorrector', () => {
  it('bỏ qua độ lệch nhỏ hoặc chỉ xuất hiện một lần', () => {
    const corrector = new DriftCorrector();
    expect(corrector.shouldSeek(0.3, 0)).toBe(false);
    expect(corrector.shouldSeek(2, 500)).toBe(false);
    expect(corrector.shouldSeek(0.1, 1_000)).toBe(false);
    expect(corrector.shouldSeek(2, 1_500)).toBe(false);
  });

  it('seek khi lệch liên tiếp, rồi nghỉ trước lần seek sau', () => {
    const corrector = new DriftCorrector();
    corrector.shouldSeek(-2, 0);
    expect(corrector.shouldSeek(-2, 500)).toBe(true);
    corrector.onSeek();
    corrector.shouldSeek(-2, 1_000);
    expect(corrector.shouldSeek(-2, 1_500)).toBe(false);
    expect(corrector.shouldSeek(-2, 7_000)).toBe(true);
  });
});

describe('DriftCorrector lead', () => {
  it('học độ trễ sau mỗi lần seek để bù cho lần sau', () => {
    const corrector = new DriftCorrector();
    corrector.onSeek();
    corrector.shouldSeek(-0.5, 0);
    expect(corrector.lead).toBe(0.5);

    // Không seek thì độ lệch không làm đổi lead
    corrector.shouldSeek(-0.2, 500);
    expect(corrector.lead).toBe(0.5);

    corrector.onSeek();
    corrector.shouldSeek(0.1, 1_000);
    expect(corrector.lead).toBeCloseTo(0.4);
  });
});

describe('ServerClock', () => {
  it('tin mẫu có round-trip ngắn nhất', () => {
    let local = 1_000;
    const clock = new ServerClock(() => local);

    // Server nhanh hơn 5000 ms, round-trip 20 ms
    local = 1_020;
    clock.addPong(1_000, 6_010);
    expect(clock.now()).toBe(6_020);

    // Mẫu chậm và lệch một chiều không làm hỏng kết quả
    local = 2_000;
    clock.addPong(1_100, 6_900);
    expect(clock.now()).toBe(7_000);
  });
});
