import { Component, computed, inject } from '@angular/core';
import { RoomSocket } from '../room-socket';

const SEAT_NAMES = ['A1', 'A2', 'A3', 'A4', 'A5', 'A6'];

@Component({
  selector: 'app-seats',
  templateUrl: './seats.html',
  styleUrl: './seats.css',
})
export class Seats {
  protected readonly room = inject(RoomSocket);

  protected readonly seats = computed(() =>
    SEAT_NAMES.map((name) => {
      const member = this.room.members().find((m) => m.seat === name);
      const reactions = this.room.reactions().filter((r) => r.memberId === member?.id);
      return { name, member, reactions };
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
