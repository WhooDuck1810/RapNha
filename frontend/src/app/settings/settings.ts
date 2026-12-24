import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Auth } from '../account/auth';
import { apiErrorMessage } from '../room/room-api';

/** Trang đổi mật khẩu, chỉ dùng trong chế độ riêng tư. */
@Component({
  selector: 'app-settings',
  imports: [RouterLink],
  templateUrl: './settings.html',
  styleUrl: '../login/login.css',
})
export class Settings {
  protected readonly auth = inject(Auth);

  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected async changePassword(
    event: Event,
    current: string,
    next: string,
    repeated: string,
  ): Promise<void> {
    event.preventDefault();
    this.error.set('');
    this.done.set('');
    if (next !== repeated) {
      this.error.set('Hai lần nhập mật khẩu mới không giống nhau.');
      return;
    }
    this.busy.set(true);
    try {
      await this.auth.changePassword(current, next);
      this.done.set('Đã đổi mật khẩu.');
      (event.target as HTMLFormElement).reset();
    } catch (error) {
      this.error.set(apiErrorMessage(error as HttpErrorResponse));
    } finally {
      this.busy.set(false);
    }
  }
}
