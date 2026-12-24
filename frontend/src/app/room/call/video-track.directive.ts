import { Directive, ElementRef, effect, inject, input } from '@angular/core';
import type { VideoTrack } from 'livekit-client';

/** Gắn track LiveKit vào thẻ video. attach() cũng giúp adaptive stream biết kích thước đang hiển thị. */
@Directive({ selector: 'video[appVideoTrack]' })
export class VideoTrackDirective {
  readonly appVideoTrack = input.required<VideoTrack>();

  constructor() {
    const video = inject<ElementRef<HTMLVideoElement>>(ElementRef).nativeElement;
    effect((onCleanup) => {
      const track = this.appVideoTrack();
      track.attach(video);
      onCleanup(() => track.detach(video));
    });
  }
}
