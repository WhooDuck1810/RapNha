import { Component, computed, inject, output, signal } from '@angular/core';
import { Icon } from '../icon/icon';
import { RoomSocket } from '../room-socket';
import { DuckStrength, ViewingSettings } from '../viewing-settings';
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
  protected readonly room = inject(RoomSocket);
  protected readonly settings = inject(MediaSettings);
  protected readonly viewing = inject(ViewingSettings);

  protected readonly strengths: { value: DuckStrength; label: string }[] = [
    { value: 'light', label: 'Giảm nhẹ' },
    { value: 'medium', label: 'Giảm vừa' },
    { value: 'strong', label: 'Giảm mạnh' },
  ];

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
