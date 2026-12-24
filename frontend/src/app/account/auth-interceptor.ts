import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { Auth } from './auth';

/** Chỉ những API này quan tâm người gọi là ai. */
const NEEDS_TOKEN = /^\/api\/(me|rooms)(\/|$)/;

/** Gắn access token. Token bị từ chối (ví dụ server vừa khởi động lại) thì đổi token rồi thử lại một lần. */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  if (!NEEDS_TOKEN.test(request.url)) {
    return next(request);
  }
  const auth = inject(Auth);
  const send = () =>
    from(auth.accessToken()).pipe(switchMap((token) => next(withToken(request, token))));

  return send().pipe(
    catchError((error: HttpErrorResponse) =>
      error.status === 401 && auth.session()
        ? from(auth.refresh()).pipe(switchMap(send))
        : throwError(() => error),
    ),
  );
};

function withToken(request: HttpRequest<unknown>, token?: string): HttpRequest<unknown> {
  return token ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request;
}
