import { Component, computed, inject, signal } from '@angular/core';
import { RoomSocket } from '../room-socket';
import { UploadedVideo, Uploads } from './uploads';

const GB = 1024 ** 3;

/** Chọn file để tải lên, theo dõi convert và thêm vào hàng đợi. */
@Component({
  selector: 'app-upload-panel',
  templateUrl: './upload-panel.html',
  styleUrl: './upload-panel.css',
})
export class UploadPanel {
  protected readonly room = inject(RoomSocket);
  protected readonly uploads = inject(Uploads);

  protected readonly file = signal<File | null>(null);
  protected readonly confirmed = signal(false);

  protected readonly tooBig = computed(() => {
    const max = this.uploads.usage()?.maxFileBytes;
    return max !== undefined && (this.file()?.size ?? 0) > max;
  });
  protected readonly canSend = computed(
    () => !!this.file()?.size && this.confirmed() && !this.tooBig() && !this.uploads.sending(),
  );

  constructor() {
    this.uploads.refresh();
  }

  protected pick(input: HTMLInputElement): void {
    this.file.set(input.files?.[0] ?? null);
  }

  protected send(event: Event, input: HTMLInputElement): void {
    event.preventDefault();
    const file = this.file();
    if (file && this.canSend()) {
      void this.uploads.send(file, this.confirmed());
      input.value = '';
      this.file.set(null);
      this.confirmed.set(false);
    }
  }

  protected addToQueue(video: UploadedVideo): void {
    this.room.send({ type: 'queueAddUpload', uploadId: video.id });
  }

  protected inQueue(video: UploadedVideo): boolean {
    return this.room.queue().some((item) => item.videoId === video.videoId);
  }

  protected delete(video: UploadedVideo): void {
    if (video.status !== 'READY' || confirm(`Xoá "${video.title}"? Không lấy lại được.`)) {
      void this.uploads.delete(video);
    }
  }

  /** null khi không có gì đang chạy. */
  protected percent(video: UploadedVideo): number | null {
    const sending = this.uploads.sending();
    if (sending?.id === video.id) {
      return sending.percent;
    }
    return video.status === 'CONVERTING' ? video.progress : null;
  }

  protected statusLabel(video: UploadedVideo): string {
    const percent = this.percent(video);
    switch (video.status) {
      case 'UPLOADING':
        return percent === null ? 'Đang tải lên' : `Đang tải lên ${percent}%`;
      case 'WAITING':
        return 'Đang chờ convert';
      case 'CONVERTING':
        return `Đang convert ${percent}%`;
      case 'FAILED':
        return video.error ?? 'Convert không thành công';
      case 'READY':
        return `${video.maxHeight}p, ${this.gigabytes(video.sizeBytes)}`;
    }
  }

  protected gigabytes(bytes: number): string {
    const megabytes = bytes / 1024 ** 2;
    return megabytes < 1000
      ? `${Math.max(1, Math.round(megabytes))} MB`
      : `${(bytes / GB).toFixed(1).replace('.', ',')} GB`;
  }
}
