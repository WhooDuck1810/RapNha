import { Component, computed, inject } from '@angular/core';
import { Call } from '../call/call';
import { VideoTrackDirective } from '../call/video-track.directive';
import { RoomSocket } from '../room-socket';

const SEAT_NAMES = ['A1', 'A2', 'A3', 'A4', 'A5', 'A6'];

@Component({
  selector: 'app-seats',
  imports: [VideoTrackDirective],
  templateUrl: './seats.html',
  styleUrl: './seats.css',
})
export class Seats {
  protected readonly room = inject(RoomSocket);
  private readonly call = inject(Call);

  protected readonly seats = computed(() =>
    SEAT_NAMES.map((name) => {
      const member = this.room.members().find((m) => m.seat === name);
      const id = member?.id ?? '';
      return {
        name,
        member,
        isMe: id === this.room.memberId(),
        video: this.call.videos().get(id),
        speaking: this.call.speaking().has(id),
        inCall: this.call.mics().has(id),
        micOn: this.call.mics().get(id) ?? false,
        reactions: this.room.reactions().filter((reaction) => reaction.memberId === id),
      };
    }),
  );

  /** "Trần Hữu Đức" -> "TĐ" */
  protected initials(nickname: string): string {
    const words = nickname.trim().split(/\s+/);
    const picked = words.length > 1 ? [words[0], words[words.length - 1]] : words;
    return picked.map((word) => [...word][0].toLocaleUpperCase('vi')).join('');
  }

  protected kick(id: string, nickname: string): void {
    if (confirm(`Mời ${nickname} ra khỏi phòng?`)) {
      this.room.send({ type: 'kick', memberId: id });
    }
  }
}
