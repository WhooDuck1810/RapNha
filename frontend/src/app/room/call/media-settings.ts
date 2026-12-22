import { Injectable, signal } from '@angular/core';

export type DeviceKind = 'audioinput' | 'videoinput' | 'audiooutput';

const STORAGE_KEYS: Record<DeviceKind, string> = {
  audioinput: 'rapnha.mic',
  videoinput: 'rapnha.camera',
  audiooutput: 'rapnha.speaker',
};

/** Thiết bị người dùng đã chọn, và ý định bật mic/camera khi vào phòng. */
@Injectable({ providedIn: 'root' })
export class MediaSettings {
  readonly devices = signal<MediaDeviceInfo[]>([]);
  readonly selected = signal<Record<DeviceKind, string>>({
    audioinput: localStorage.getItem(STORAGE_KEYS.audioinput) ?? '',
    videoinput: localStorage.getItem(STORAGE_KEYS.videoinput) ?? '',
    audiooutput: localStorage.getItem(STORAGE_KEYS.audiooutput) ?? '',
  });

  /** Luôn bắt đầu ở trạng thái tắt, chỉ bật khi người dùng bấm. */
  readonly startWithMic = signal(false);
  readonly startWithCamera = signal(false);

  readonly canChooseSpeaker = 'setSinkId' in HTMLMediaElement.prototype;

  select(kind: DeviceKind, deviceId: string): void {
    this.selected.update((selected) => ({ ...selected, [kind]: deviceId }));
    localStorage.setItem(STORAGE_KEYS[kind], deviceId);
  }

  ofKind(kind: DeviceKind): MediaDeviceInfo[] {
    // Trước khi được cấp quyền, trình duyệt giấu id và tên thiết bị.
    return this.devices().filter((device) => device.kind === kind && device.deviceId);
  }

  async refreshDevices(): Promise<void> {
    this.devices.set((await navigator.mediaDevices?.enumerateDevices()) ?? []);
  }

  /** Mở mic hoặc camera đã chọn; trình duyệt sẽ hỏi quyền nếu cần. */
  async open(kind: 'audioinput' | 'videoinput'): Promise<MediaStream> {
    if (!navigator.mediaDevices) {
      throw new DOMException('Needs a secure context', 'SecurityError');
    }
    const deviceId = this.selected()[kind] || undefined;
    const stream = await navigator.mediaDevices.getUserMedia(
      kind === 'videoinput'
        ? { video: { deviceId, width: 640, height: 360 } }
        : { audio: { deviceId } },
    );
    await this.refreshDevices();
    return stream;
  }
}

export function mediaErrorMessage(error: unknown, device: 'mic' | 'camera'): string {
  switch ((error as DOMException)?.name) {
    case 'NotAllowedError':
      return `Trình duyệt chưa cho dùng ${device}. Cấp quyền ở thanh địa chỉ rồi thử lại.`;
    case 'NotFoundError':
    case 'OverconstrainedError':
      return `Không tìm thấy ${device} trên máy này.`;
    case 'NotReadableError':
      return `Có chương trình khác đang dùng ${device}. Tắt chương trình đó rồi thử lại.`;
    case 'SecurityError':
      return `Trình duyệt chỉ cho dùng ${device} trên HTTPS hoặc localhost.`;
    default:
      return `Không mở được ${device}.`;
  }
}
