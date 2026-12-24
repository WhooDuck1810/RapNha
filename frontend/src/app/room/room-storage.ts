import { Injectable } from '@angular/core';

export interface SavedSeat {
  nickname: string;
  memberToken: string;
}

/**
 * Token chủ phòng nằm trong localStorage để đóng tab vẫn còn quyền. Token ghế nằm trong
 * sessionStorage, nên mỗi tab là một người riêng và tải lại trang vẫn giữ ghế.
 */
@Injectable({ providedIn: 'root' })
export class RoomStorage {
  saveHostToken(code: string, token: string): void {
    localStorage.setItem(`rapnha.host.${code}`, token);
  }

  hostToken(code: string): string | undefined {
    return localStorage.getItem(`rapnha.host.${code}`) ?? undefined;
  }

  saveSeat(code: string, seat: SavedSeat): void {
    sessionStorage.setItem(`rapnha.seat.${code}`, JSON.stringify(seat));
    localStorage.setItem('rapnha.nickname', seat.nickname);
  }

  seat(code: string): SavedSeat | undefined {
    const saved = sessionStorage.getItem(`rapnha.seat.${code}`);
    return saved ? (JSON.parse(saved) as SavedSeat) : undefined;
  }

  clearSeat(code: string): void {
    sessionStorage.removeItem(`rapnha.seat.${code}`);
  }

  /** Mã ngẫu nhiên của trình duyệt này. Server dùng nó để người bị mời ra không vào lại phòng. */
  browserId(): string {
    let id = localStorage.getItem('rapnha.browser');
    if (!id) {
      const bytes = crypto.getRandomValues(new Uint8Array(24));
      id = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
      localStorage.setItem('rapnha.browser', id);
    }
    return id;
  }

  lastNickname(): string {
    return localStorage.getItem('rapnha.nickname') ?? '';
  }
}
