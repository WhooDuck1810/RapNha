import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Auth, Session } from './auth';
import { authInterceptor } from './auth-interceptor';

const session = (accessToken: string): Session => ({
  accessToken,
  expiresInSeconds: 600,
  displayName: 'An',
  avatarUrl: null,
});

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('Đăng nhập', () => {
  let http: HttpTestingController;
  let auth: Auth;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(Auth);
  });

  afterEach(() => http.verify());

  it('không hỏi session khi server chưa cấu hình đăng nhập', async () => {
    http.expectOne('/api/features').flush({ login: false });
    expect(await auth.accessToken()).toBeUndefined();
  });

  it('gắn token vào request và đổi token khi bị từ chối', async () => {
    http.expectOne('/api/features').flush({ login: true });
    await settle();
    http.expectOne('/api/auth/refresh').flush(session('cu'));
    await settle();

    let answer: unknown;
    TestBed.inject(HttpClient)
      .get('/api/me/history')
      .subscribe((value) => (answer = value));
    await settle();
    const first = http.expectOne('/api/me/history');
    expect(first.request.headers.get('Authorization')).toBe('Bearer cu');
    first.flush(null, { status: 401, statusText: 'Unauthorized' });
    await settle();
    http.expectOne('/api/auth/refresh').flush(session('moi'));
    await settle();
    const second = http.expectOne('/api/me/history');
    expect(second.request.headers.get('Authorization')).toBe('Bearer moi');
    second.flush([]);

    expect(answer).toEqual([]);
  });

  it('nhiều nơi cùng đổi token thì chỉ gửi một request', async () => {
    http.expectOne('/api/features').flush({ login: false });
    const both = Promise.all([auth.refresh(), auth.refresh()]);
    http.expectOne('/api/auth/refresh').flush(session('a'));
    await both;
    expect(auth.session()?.accessToken).toBe('a');
  });

  it('mất mạng khi đổi token thì vẫn giữ session', async () => {
    http.expectOne('/api/features').flush({ login: false });
    auth.session.set(session('a'));
    const refreshed = auth.refresh();
    http.expectOne('/api/auth/refresh').error(new ProgressEvent('error'));
    await refreshed;
    expect(auth.session()).not.toBeNull();
  });
});
