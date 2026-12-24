import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../account/auth';
import { apiErrorMessage } from '../room/room-api';

@Component({
  selector: 'app-login',
  imports: [RouterLink],
  templateUrl: './login.html',
  styleUrl: './login.css',
})
export class Login {
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);

  /** Trang cần quay lại sau khi đăng nhập, lấy từ ?tiep= */
  readonly tiep = input<string>();

  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async signIn(event: Event, name: string, password: HTMLInputElement): Promise<void> {
    event.preventDefault();
    this.busy.set(true);
    this.error.set('');
    try {
      await this.auth.signIn(name, password.value);
      await this.router.navigateByUrl(this.tiep() ?? '/');
    } catch (error) {
      this.error.set(apiErrorMessage(error as HttpErrorResponse));
      password.value = '';
      password.focus();
    } finally {
      this.busy.set(false);
    }
  }
}
