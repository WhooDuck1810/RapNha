import { Injectable, computed, effect, signal } from '@angular/core';

export type DuckStrength = 'light' | 'medium' | 'strong';

/** Phần âm lượng phim còn lại khi có người nói. */
const DUCKED_GAIN: Record<DuckStrength, number> = { light: 0.6, medium: 0.35, strong: 0.15 };

const STORAGE_KEY = 'rapnha.viewing';

interface Saved {
  duck: boolean;
  duckStrength: DuckStrength;
  lowPower: boolean;
  suggestionDismissed: boolean;
}

const DEFAULTS: Saved = {
  duck: true,
  duckStrength: 'medium',
  lowPower: false,
  suggestionDismissed: false,
};

/** Tuỳ chọn xem của riêng máy này, không đồng bộ với người khác trong phòng. */
@Injectable({ providedIn: 'root' })
export class ViewingSettings {
  private readonly saved = read();

  readonly duck = signal(this.saved.duck);
  readonly duckStrength = signal(this.saved.duckStrength);
  readonly lowPower = signal(this.saved.lowPower);

  readonly duckedGain = computed(() => (this.duck() ? DUCKED_GAIN[this.duckStrength()] : 1));

  private readonly suggestionDismissed = signal(this.saved.suggestionDismissed);
  private readonly struggling = signal(looksWeak());

  /** Chỉ gợi ý; chế độ tiết kiệm không bao giờ tự bật. */
  readonly suggestLowPower = computed(
    () => this.struggling() && !this.lowPower() && !this.suggestionDismissed(),
  );

  constructor() {
    effect(() => document.documentElement.classList.toggle('low-power', this.lowPower()));
    effect(() => {
      const saved: Saved = {
        duck: this.duck(),
        duckStrength: this.duckStrength(),
        lowPower: this.lowPower(),
        suggestionDismissed: this.suggestionDismissed(),
      };
      localStorage.setItem(STORAGE_KEY, JSON.stringify(saved));
    });
  }

  /** LiveKit báo CPU không theo kịp khi gửi webcam. */
  reportStruggling(): void {
    this.struggling.set(true);
  }

  dismissSuggestion(): void {
    this.suggestionDismissed.set(true);
  }
}

function read(): Saved {
  try {
    return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') };
  } catch {
    return DEFAULTS;
  }
}

function looksWeak(): boolean {
  // deviceMemory chỉ có trên Chrome và Edge
  const memory = (navigator as { deviceMemory?: number }).deviceMemory ?? 8;
  return (navigator.hardwareConcurrency ?? 8) <= 4 || memory <= 4;
}
