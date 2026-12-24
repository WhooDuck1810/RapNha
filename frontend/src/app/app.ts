import { Component, effect, inject, untracked } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { Auth } from './account/auth';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: '<router-outlet />',
})
export class App {
  private readonly auth = inject(Auth);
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
