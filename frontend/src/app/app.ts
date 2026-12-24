import { Component, computed, effect, inject, untracked } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { Auth } from './account/auth';

const TIME = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'short' });

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly auth = inject(Auth);

  protected readonly stopTime = computed(() => {
    const stopsAt = this.auth.serverStopsAt();
    return stopsAt && TIME.format(new Date(stopsAt));
  });
  private readonly router = inject(Router);

  constructor() {
    // Phiên kết thúc khi đang mở trang: đăng xuất, hoặc bị kết thúc từ nơi khác
    let signedIn = false;
    effect(() => {
      const wasSignedIn = signedIn;
      signedIn = this.auth.session() !== null;
      if (wasSignedIn && this.auth.mustSignIn()) {
        untracked(() =>
          this.router.navigate(['/dang-nhap'], { queryParams: { tiep: this.router.url } }),
        );
      }
    });
  }
}
