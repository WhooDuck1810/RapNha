import { Component, computed, inject, input, output } from '@angular/core';
import { DeviceKind, MediaSettings } from './media-settings';

@Component({
  selector: 'app-device-select',
  template: `
    <label>
      <span>{{ label() }}</span>
      <select #list [disabled]="devices().length === 0" (change)="picked.emit(list.value)">
        @for (device of devices(); track device.deviceId) {
          <option [value]="device.deviceId" [selected]="device.deviceId === selected()">
            {{ device.label || label() + ' ' + ($index + 1) }}
          </option>
        } @empty {
          <option>Bật {{ label().toLowerCase() }} để chọn</option>
        }
      </select>
    </label>
  `,
  styles: `
    label {
      display: grid;
      gap: 0.25rem;
      font-size: 0.8125rem;
      font-weight: 600;
    }
    select {
      width: 100%;
      height: 2.5rem;
      padding: 0 0.625rem;
      border: 1px solid var(--line);
      border-radius: 0.5rem;
      background: var(--raised);
      color: var(--text);
      font: inherit;
      font-weight: 400;
      text-overflow: ellipsis;
    }
  `,
})
export class DeviceSelect {
  private readonly settings = inject(MediaSettings);

  readonly kind = input.required<DeviceKind>();
  readonly label = input.required<string>();
  readonly picked = output<string>();

  protected readonly devices = computed(() => this.settings.ofKind(this.kind()));
  protected readonly selected = computed(() => this.settings.selected()[this.kind()]);
}
