import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, OnDestroy, effect, inject, signal, untracked } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FeatureService } from '../../features';
import { HlsSource } from '../player/hls-player';
import { apiErrorMessage } from '../room-api';
import { RoomSocket } from '../room-socket';

export type UploadStatus = 'UPLOADING' | 'WAITING' | 'CONVERTING' | 'READY' | 'FAILED';

export interface UploadedVideo {
  id: string;
  /** Id dùng trong hàng đợi, dạng "upload:<id>". */
  videoId: string;
  title: string;
  uploadedBy: string;
  status: UploadStatus;
  progress: number;
  error: string | null;
  canRetry: boolean;
  sizeBytes: number;
  durationSeconds: number | null;
  maxHeight: number | null;
  canManage: boolean;
  playlistUrl: string | null;
}

interface Usage {
  maxFileBytes: number;
  maxTotalBytes: number;
  usedBytes: number;
}

const POLL_MS = 2_000;
const MAX_TITLE_LENGTH = 120;

export function isUpload(videoId: string): boolean {
  return videoId.startsWith('upload:');
}

/** Video tải lên của phòng. Nằm ở cấp phòng nên đổi tab trong lúc đang gửi file cũng không bị ngắt. */
@Injectable()
export class Uploads implements OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly room = inject(RoomSocket);
  private readonly features = inject(FeatureService).features;

  readonly videos = signal<UploadedVideo[]>([]);
  readonly usage = signal<Usage | null>(null);
  readonly error = signal('');
  /** File mà tab này đang gửi lên, null nếu không có. */
  readonly sending = signal<{ id: string; percent: number } | null>(null);

  private request?: XMLHttpRequest;
  private pollTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    // Hàng đợi có video chưa biết tên thì hỏi lại danh sách
    effect(() => {
      const ids = this.room.queue().map((item) => item.videoId);
      const known = untracked(() => this.videos());
      if (ids.some((id) => isUpload(id) && !known.some((video) => video.videoId === id))) {
        untracked(() => this.refresh());
      }
    });
  }

  title(videoId: string): string | undefined {
    return this.videos().find((video) => video.videoId === videoId)?.title;
  }

  async findSource(videoId: string): Promise<HlsSource> {
    await this.load();
    const video = this.videos().find((candidate) => candidate.videoId === videoId);
    if (!video?.playlistUrl) {
      throw new Error('Uploaded video is not available');
    }
    return { url: video.playlistUrl, title: video.title };
  }

  /** Tải danh sách, và tự hỏi lại khi còn video đang xử lý. */
  refresh(): void {
    this.load().catch(() => this.schedulePoll());
  }

  async send(file: File, rightsConfirmed: boolean): Promise<void> {
    this.error.set('');
    try {
      const title = file.name.replace(/\.[^.]+$/, '').slice(0, MAX_TITLE_LENGTH) || 'Video';
      const { id } = await firstValueFrom(
        this.http.post<UploadedVideo>(
          this.url(),
          { title, sizeBytes: file.size, rightsConfirmed },
          { headers: this.headers() },
        ),
      );
      this.sending.set({ id, percent: 0 });
      this.refresh();
      await this.sendFile(id, file);
    } catch (error) {
      this.error.set(
        error instanceof HttpErrorResponse
          ? apiErrorMessage(error)
          : 'Gửi file không thành công. Bạn thử lại nhé.',
      );
    } finally {
      this.sending.set(null);
      this.refresh();
    }
  }

  retry(video: UploadedVideo): Promise<void> {
    return this.change(() =>
      this.http.post<void>(this.url(`/${video.id}/retry`), null, { headers: this.headers() }),
    );
  }

  /** Huỷ nếu chưa xong, xoá nếu đã xong. */
  async delete(video: UploadedVideo): Promise<void> {
    const wasSending = this.sending()?.id === video.id;
    await this.change(() =>
      this.http.delete<void>(this.url(`/${video.id}`), { headers: this.headers() }),
    );
    if (wasSending) {
      this.request?.abort();
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.pollTimer);
    this.request?.abort();
  }

  private async change(action: () => ReturnType<HttpClient['delete']>): Promise<void> {
    this.error.set('');
    try {
      await firstValueFrom(action());
    } catch (error) {
      this.error.set(apiErrorMessage(error as HttpErrorResponse));
    }
    this.refresh();
  }

  private async load(): Promise<void> {
    if (!this.features().upload) {
      return;
    }
    const list = await firstValueFrom(
      this.http.get<{ videos: UploadedVideo[]; usage: Usage }>(this.url(), {
        headers: this.headers(),
      }),
    );
    this.videos.set(list.videos);
    this.usage.set(list.usage);
    if (list.videos.some((video) => !['READY', 'FAILED'].includes(video.status))) {
      this.schedulePoll();
    }
  }

  private schedulePoll(): void {
    clearTimeout(this.pollTimer);
    this.pollTimer = setTimeout(() => {
      if (this.room.status() !== 'closed') {
        this.refresh();
      }
    }, POLL_MS);
  }

  /** Dùng XMLHttpRequest vì fetch chưa cho biết đã gửi được bao nhiêu. */
  private sendFile(id: string, file: File): Promise<void> {
    return new Promise((resolve, reject) => {
      const request = new XMLHttpRequest();
      this.request = request;
      request.open('PUT', this.url(`/${id}/file`));
      request.setRequestHeader('X-Member-Token', this.room.memberToken());
      request.setRequestHeader('Content-Type', 'application/octet-stream');
      request.upload.onprogress = ({ loaded, total }) =>
        this.sending.set({ id, percent: Math.floor((100 * loaded) / total) });
      request.onload = () =>
        request.status === 204 ? resolve() : reject(new Error(`Upload failed: ${request.status}`));
      request.onerror = () => reject(new Error('Upload failed'));
      // Người dùng tự huỷ thì không phải lỗi
      request.onabort = () => resolve();
      request.send(file);
    });
  }

  private url(path = ''): string {
    return `/api/rooms/${this.room.roomCode()}/uploads${path}`;
  }

  private headers(): Record<string, string> {
    return { 'X-Member-Token': this.room.memberToken() };
  }
}
