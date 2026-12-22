import { Component, computed, inject, output, signal } from '@angular/core';
import { Icon } from '../icon/icon';
import { Call } from './call';
import { DeviceSelect } from './device-select';
import { MediaSettings } from './media-settings';

@Component({
  selector: 'app-call-panel',
  imports: [DeviceSelect, Icon],
  templateUrl: './call-panel.html',
  styleUrl: './call-panel.css',
})
export class CallPanel {
  protected readonly call = inject(Call);
  protected readonly settings = inject(MediaSettings);

  readonly left = output<void>();

  protected readonly showSettings = signal(false);
  protected readonly busy = computed(() => this.call.state() === 'connecting');
  protected readonly statusText = computed(() => {
    switch (this.call.state()) {
      case 'idle':
        return 'Bật mic hoặc camera để gọi';
      case 'connecting':
        return 'Đang vào cuộc gọi…';
      case 'reconnecting':
        return 'Cuộc gọi đang nối lại…';
      case 'connected':
        return `Đang gọi, ${this.call.mics().size} người`;
    }
  });

  protected toggleSettings(): void {
    this.showSettings.update((shown) => !shown);
    void this.settings.refreshDevices();
  }
}
