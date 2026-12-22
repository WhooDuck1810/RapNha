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
    harness = await RouterTestingHarness.create('/');
    page = harness.fixture.nativeElement;
  });

  afterEach(() => http.verify());

  const healthText = () => page.querySelector('.health')?.textContent;

  it('hiện tiêu đề và báo máy chủ đang chạy', async () => {
    http.expectOne('/api/health').flush({ status: 'UP', database: 'UP' });
    await harness.fixture.whenStable();

    expect(page.querySelector('h1')?.textContent).toContain('Tối nay xem gì?');
    expect(healthText()).toContain('Máy chủ và database đang chạy');
  });

  it('báo mất kết nối database khi backend trả 503', async () => {
    http
      .expectOne('/api/health')
      .flush(
        { status: 'DOWN', database: 'DOWN' },
        { status: 503, statusText: 'Service Unavailable' },
      );
    await harness.fixture.whenStable();

    expect(healthText()).toContain('mất kết nối database');
  });
});
