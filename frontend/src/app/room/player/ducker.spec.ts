import { Ducker } from './ducker';

describe('Giảm tiếng phim', () => {
  /** Chạy từng bước 50 ms và trả về hệ số ở cuối. */
  function run(ducker: Ducker, from: number, to: number, speaking: boolean, gain = 0.4): number {
    let result = 1;
    for (let now = from; now <= to; now += 50) {
      result = ducker.step(speaking, gain, now);
    }
    return result;
  }

  it('giảm dần chứ không tụt ngay, rồi dừng ở mức đã chọn', () => {
    const ducker = new Ducker();
    const early = run(ducker, 0, 100, true);
    expect(early).toBeLessThan(1);
    expect(early).toBeGreaterThan(0.4);
    expect(run(ducker, 150, 1_000, true)).toBeCloseTo(0.4);
  });

  it('không lên xuống khi người nói ngắt câu', () => {
    const ducker = new Ducker();
    run(ducker, 0, 1_000, true);
    expect(run(ducker, 1_050, 2_000, false)).toBeCloseTo(0.4);
    expect(run(ducker, 2_050, 2_500, true)).toBeCloseTo(0.4);
  });

  it('trả lại đúng âm lượng ban đầu sau khi mọi người nói xong', () => {
    const ducker = new Ducker();
    run(ducker, 0, 1_000, true);
    expect(run(ducker, 1_050, 2_600, false)).toBeLessThan(1);
    expect(run(ducker, 2_650, 4_000, false)).toBe(1);
  });

  it('sau một khoảng im lặng dài vẫn giảm từ từ', () => {
    const ducker = new Ducker();
    run(ducker, 0, 1_000, false);
    ducker.step(true, 0.4, 60_000);
    expect(ducker.step(true, 0.4, 60_050)).toBeGreaterThan(0.8);
  });

  it('tắt tính năng thì tiếng tăng lại dù vẫn có người nói', () => {
    const ducker = new Ducker();
    run(ducker, 0, 1_000, true);
    expect(run(ducker, 1_050, 8_000, true, 1)).toBe(1);
  });
});
