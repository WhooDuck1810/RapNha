import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Auth } from './auth';

/** Trong chế độ riêng tư, chưa đăng nhập thì chuyển sang trang đăng nhập và nhớ trang đang định vào. */
export const loginGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(Auth);
  const router = inject(Router);
  await auth.accessToken();
  return auth.mustSignIn()
    ? router.createUrlTree(['/dang-nhap'], { queryParams: { tiep: state.url } })
    : true;
};
