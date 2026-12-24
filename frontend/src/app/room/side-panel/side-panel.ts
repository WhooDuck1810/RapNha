import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  ElementRef,
  afterRenderEffect,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { FeatureService } from '../../features';
import { apiErrorMessage } from '../room-api';
import { QueueItem } from '../room.models';
import { RoomSocket } from '../room-socket';
import { UploadPanel } from '../uploads/upload-panel';
import { Uploads, isUpload } from '../uploads/uploads';
import { YouTubeApiClient, YouTubeVideo } from '../youtube-api-client';

const LOOKS_LIKE_A_LINK = /^(https?:\/\/|(www\.|m\.|music\.)?youtube\.com\/|youtu\.be\/)/i;

@Component({
  selector: 'app-side-panel',
  imports: [RouterLink, UploadPanel],
  providers: [YouTubeApiClient],
  templateUrl: './side-panel.html',
  styleUrl: './side-panel.css',
})
export class SidePanel {
  protected readonly room = inject(RoomSocket);
  protected readonly features = inject(FeatureService).features;
  private readonly youTube = inject(YouTubeApiClient);
  private readonly uploads = inject(Uploads);

  protected readonly tab = signal<'chat' | 'queue'>('chat');
  /** null khi không ở màn hình kết quả tìm kiếm. */
  protected readonly results = signal<YouTubeVideo[] | null>(null);
  protected readonly showUploads = signal(false);
  protected readonly searching = signal(false);
  protected readonly searchError = signal('');
  private readonly titles = signal<Record<string, string>>({});

  private readonly messages = viewChild<ElementRef<HTMLElement>>('messages');

  constructor() {
    afterRenderEffect(() => {
      this.room.chat();
      const list = this.messages()?.nativeElement;
      list?.scrollTo({ top: list.scrollHeight });
    });

    effect(() => {
      const ids = this.room
        .queue()
        .map((item) => item.videoId)
        .filter((id) => !isUpload(id));
      if (this.features().youTubeSearch && this.room.status() === 'joined') {
        untracked(() => this.loadTitles(ids));
      }
    });
  }

  protected sendChat(event: Event, input: HTMLInputElement): void {
    event.preventDefault();
    const text = input.value.trim();
    if (text) {
      this.room.send({ type: 'chat', text });
      input.value = '';
    }
  }

  /** Link thì thêm thẳng vào hàng đợi, còn lại coi là từ khoá. */
  protected addOrSearch(event: Event, input: HTMLInputElement): void {
    event.preventDefault();
    const text = input.value.trim();
    if (!text) {
      return;
    }
    if (!this.features().youTubeSearch || LOOKS_LIKE_A_LINK.test(text)) {
      this.room.send({ type: 'queueAdd', url: text });
      input.value = '';
    } else {
      this.search(text);
    }
  }

  protected add(video: YouTubeVideo): void {
    this.titles.update((titles) => ({ ...titles, [video.videoId]: video.title }));
    this.room.send({ type: 'queueAdd', url: watchUrl(video.videoId) });
    this.closeResults();
  }

  protected closeResults(): void {
    this.results.set(null);
    this.searchError.set('');
  }

  protected voted(item: QueueItem): boolean {
    return item.voters.includes(this.room.memberId());
  }

  protected title(item: QueueItem, index: number): string {
    return this.titles()[item.videoId] ?? this.uploads.title(item.videoId) ?? `Video ${index + 1}`;
  }

  protected readonly watchUrl = watchUrl;
  protected readonly isUpload = isUpload;

  protected thumbnail(videoId: string): string {
    return `https://i.ytimg.com/vi/${videoId}/mqdefault.jpg`;
  }

  private search(query: string): void {
    this.searching.set(true);
    this.searchError.set('');
    this.youTube.search(query).subscribe({
      next: (videos) => {
        this.searching.set(false);
        this.results.set(videos);
      },
      error: (error: HttpErrorResponse) => {
        this.searching.set(false);
        this.searchError.set(apiErrorMessage(error));
      },
    });
  }

  private loadTitles(ids: string[]): void {
    const missing = ids.filter((id) => !(id in this.titles()));
    if (missing.length > 0) {
      this.youTube.titles([...new Set(missing)]).subscribe({
        next: (found) => this.titles.update((titles) => ({ ...titles, ...found })),
        // Không có tên thì vẫn hiện "Video 1", nên không cần báo lỗi
        error: () => undefined,
      });
    }
  }
}

function watchUrl(videoId: string): string {
  return `https://www.youtube.com/watch?v=${videoId}`;
}
