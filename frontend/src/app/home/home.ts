import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { HealthService, HealthState } from '../health/health.service';

const HEALTH_LABELS: Record<HealthState, string> = {
  checking: 'Đang kiểm tra máy chủ…',
  up: 'Máy chủ và database đang chạy',
  'database-down': 'Máy chủ đang chạy nhưng mất kết nối database',
  offline: 'Chưa kết nối được máy chủ',
};

@Component({
  selector: 'app-home',
  templateUrl: './home.html',
  styleUrl: './home.css',
})
export class Home {
  protected readonly health = toSignal(inject(HealthService).check(), {
    initialValue: 'checking' as HealthState,
  });
  protected readonly healthLabel = computed(() => HEALTH_LABELS[this.health()]);
}
