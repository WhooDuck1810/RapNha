import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';

describe('Trang chủ', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const opening = RouterTestingHarness.create('/');
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('api/features').flush({ login: false, privateMode: false });
    harness = await opening;
    page = harness.fixture.nativeElement;
  });

  afterEach(() => http.verify());

  it('ẩn phần đăng nhập khi server chưa có key Google', async () => {
    http.expectOne('api/health').flush({ status: 'UP', database: 'UP' });
    await harness.fixture.whenStable();
    expect(page.querySelector('.login')).toBeNull();
  });

  const healthText = () => page.querySelector('.health')?.textContent;

  it('hiện tiêu đề và báo máy chủ đang chạy', async () => {
    http.expectOne('api/health').flush({ status: 'UP', database: 'UP' });
    await harness.fixture.whenStable();

    expect(page.querySelector('h1')?.textContent).toContain('Tối nay xem gì?');
    expect(healthText()).toContain('Máy chủ và database đang chạy');
  });

  it('báo mất kết nối database khi backend trả 503', async () => {
    http
      .expectOne('api/health')
      .flush(
        { status: 'DOWN', database: 'DOWN' },
        { status: 503, statusText: 'Service Unavailable' },
      );
    await harness.fixture.whenStable();

    expect(healthText()).toContain('mất kết nối database');
  });

  it('hiện lỗi của backend khi link không hợp lệ', async () => {
    http.expectOne('api/health').flush({ status: 'UP', database: 'UP' });
    page.querySelector<HTMLInputElement>('#video-url')!.value = 'https://example.com';
    page.querySelector('.open-form')!.dispatchEvent(new Event('submit'));
    http
      .expectOne('api/rooms')
      .flush(
        { detail: 'Đây không phải link video YouTube hợp lệ.' },
        { status: 400, statusText: 'Bad Request' },
      );
    await harness.fixture.whenStable();

    expect(page.querySelector('.open .error')?.textContent).toContain('không phải link video');
  });
});
