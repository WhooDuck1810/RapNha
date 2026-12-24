import {
  Component,
  DestroyRef,
  ElementRef,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { Auth } from '../../account/auth';
import { DeviceSelect } from '../call/device-select';
import { MediaSettings, mediaErrorMessage } from '../call/media-settings';
import { Icon } from '../icon/icon';

/** Màn hình trước khi vào phòng: đặt tên, thử camera, chọn thiết bị. */
@Component({
  selector: 'app-lobby',
  imports: [DeviceSelect, Icon],
  templateUrl: './lobby.html',
  styleUrl: './lobby.css',
})
export class Lobby {
  protected readonly settings = inject(MediaSettings);
  protected readonly auth = inject(Auth);

  readonly code = input.required<string>();
  readonly roomName = input.required<string>();
  readonly seat = input.required<string>();
  readonly nickname = input('');
  /** Phòng không có cuộc gọi: không hỏi gì về mic và camera. */
  readonly watchOnly = input(false);
  readonly entered = output<string>();

  protected readonly preview = signal<MediaStream | null>(null);
  protected readonly error = signal('');

  private readonly video = viewChild<ElementRef<HTMLVideoElement>>('video');
  private destroyed = false;

  constructor() {
    this.settings.startWithMic.set(false);
    this.settings.startWithCamera.set(false);
    void this.settings.refreshDevices();

    effect(() => {
      const video = this.video()?.nativeElement;
      if (video) {
        video.srcObject = this.preview();
      }
    });
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      stop(this.preview());
    });
  }

  protected async toggleCamera(): Promise<void> {
    if (this.settings.startWithCamera()) {
      this.settings.startWithCamera.set(false);
      this.closePreview();
    } else {
      await this.openPreview();
    }
  }

  protected async toggleMic(): Promise<void> {
    if (this.settings.startWithMic()) {
      this.settings.startWithMic.set(false);
      return;
    }
    this.error.set('');
    try {
      // Chỉ xin quyền ở đây; mic được mở lại khi đã vào phòng.
      stop(await this.settings.open('audioinput'));
      this.settings.startWithMic.set(true);
    } catch (error) {
      this.error.set(mediaErrorMessage(error, 'mic'));
    }
  }

  protected async pickCamera(deviceId: string): Promise<void> {
    this.settings.select('videoinput', deviceId);
    if (this.preview()) {
      await this.openPreview();
    }
  }

  protected enter(event: Event, nickname: string): void {
    event.preventDefault();
    if (nickname.trim()) {
      this.closePreview();
      this.entered.emit(nickname.trim());
    }
  }

  private async openPreview(): Promise<void> {
    this.closePreview();
    this.error.set('');
    try {
      const stream = await this.settings.open('videoinput');
      if (this.destroyed) {
        stop(stream);
        return;
      }
      this.preview.set(stream);
      this.settings.startWithCamera.set(true);
    } catch (error) {
      this.settings.startWithCamera.set(false);
      this.error.set(mediaErrorMessage(error, 'camera'));
    }
  }

  private closePreview(): void {
    stop(this.preview());
    this.preview.set(null);
  }
}

function stop(stream: MediaStream | null): void {
  stream?.getTracks().forEach((track) => track.stop());
}
