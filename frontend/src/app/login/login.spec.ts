import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { authInterceptor } from '../account/auth-interceptor';
import { routes } from '../app.routes';

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('Chế độ riêng tư', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes, withComponentInputBinding()),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('chưa đăng nhập thì vào trang đăng nhập, xong quay lại phòng định vào', async () => {
    const opening = RouterTestingHarness.create('/rap/ACDEFG');
    await settle();
    http.expectOne('api/features').flush({ login: false, privateMode: true });
    await settle();
    http.expectOne('api/auth/refresh').flush(null, { status: 204, statusText: 'No Content' });
    const harness = await opening;
    const router = TestBed.inject(Router);
    expect(router.url).toBe('/dang-nhap?tiep=%2Frap%2FACDEFG');

    const page = harness.fixture.nativeElement as HTMLElement;
    const password = page.querySelector<HTMLInputElement>('#login-password')!;
    const submit = async (value: string) => {
      page.querySelector<HTMLInputElement>('#login-name')!.value = 'lan';
      password.value = value;
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      await settle();
      return http.expectOne('api/auth/login');
    };

    (await submit('sai')).flush(
      { detail: 'Tên đăng nhập hoặc mật khẩu không đúng.' },
      { status: 401, statusText: 'Unauthorized' },
    );
    await settle();
    await harness.fixture.whenStable();
    expect(page.querySelector('.error')?.textContent).toContain('không đúng');
    expect(password.value).toBe('');

    const login = await submit('dung');
    expect(login.request.body).toEqual({ name: 'lan', password: 'dung' });
    login.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    http
      .expectOne('api/auth/refresh')
      .flush({ accessToken: 'a', expiresInSeconds: 600, displayName: 'lan', avatarUrl: null });
    await settle();
    await harness.fixture.whenStable();
    expect(router.url).toBe('/rap/ACDEFG');
  });
});
