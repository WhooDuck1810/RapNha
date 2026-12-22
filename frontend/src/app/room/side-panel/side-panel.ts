import { Component, ElementRef, afterRenderEffect, inject, signal, viewChild } from '@angular/core';
import { RoomSocket } from '../room-socket';

@Component({
  selector: 'app-side-panel',
  templateUrl: './side-panel.html',
  styleUrl: './side-panel.css',
})
export class SidePanel {
  protected readonly room = inject(RoomSocket);
  protected readonly tab = signal<'chat' | 'queue'>('chat');

  private readonly messages = viewChild<ElementRef<HTMLElement>>('messages');

  constructor() {
    afterRenderEffect(() => {
      this.room.chat();
      const list = this.messages()?.nativeElement;
      list?.scrollTo({ top: list.scrollHeight });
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

  protected addVideo(event: Event, input: HTMLInputElement): void {
    event.preventDefault();
    const url = input.value.trim();
    if (url) {
      this.room.send({ type: 'queueAdd', url });
      input.value = '';
    }
  }

  protected thumbnail(videoId: string): string {
    return `https://i.ytimg.com/vi/${videoId}/mqdefault.jpg`;
  }
}
