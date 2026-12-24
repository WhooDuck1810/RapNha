import { TestBed } from '@angular/core/testing';
import { Lobby } from './lobby';

describe('Màn hình vào ghế', () => {
  afterEach(() => vi.unstubAllGlobals());

  async function render(getUserMedia: () => Promise<MediaStream>) {
    vi.stubGlobal('navigator', {
      mediaDevices: { getUserMedia: vi.fn(getUserMedia), enumerateDevices: async () => [] },
    });
    const fixture = TestBed.createComponent(Lobby);
    fixture.componentRef.setInput('code', 'ACDEFG');
    fixture.componentRef.setInput('roomName', 'Rạp nhà');
    fixture.componentRef.setInput('seat', 'A2');
    fixture.componentRef.setInput('nickname', 'An');
    const entered = vi.fn();
    fixture.componentInstance.entered.subscribe(entered);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement, entered };
  }

  const cameraButton = (page: HTMLElement) =>
    page.querySelectorAll<HTMLButtonElement>('.toggles button')[1];

  it('không tự mở mic hay camera', async () => {
    const { page } = await render(async () => new Promise<MediaStream>(() => undefined));
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();
    expect(page.querySelector('.enter')?.textContent).toContain('Vào ghế A2');
  });

  it('phòng chỉ xem thì không hỏi mic và camera', async () => {
    const { fixture, page, entered } = await render(async () => new MediaStream());
    fixture.componentRef.setInput('watchOnly', true);
    await fixture.whenStable();
    expect(page.querySelector('.toggles')).toBeNull();
    expect(page.querySelector('app-device-select')).toBeNull();
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(entered).toHaveBeenCalledWith('An');
  });

  it('vẫn vào được khi trình duyệt từ chối camera', async () => {
    const { fixture, page, entered } = await render(async () => {
      throw new DOMException('denied', 'NotAllowedError');
    });
    cameraButton(page).click();
    await fixture.whenStable();
    expect(page.querySelector('.error')?.textContent).toContain('chưa cho dùng camera');

    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(entered).toHaveBeenCalledWith('An');
  });

  it('báo rõ khi máy không có camera', async () => {
    const { fixture, page } = await render(async () => {
      throw new DOMException('none', 'NotFoundError');
    });
    cameraButton(page).click();
    await fixture.whenStable();
    expect(page.querySelector('.error')?.textContent).toContain('Không tìm thấy camera');
  });
});
