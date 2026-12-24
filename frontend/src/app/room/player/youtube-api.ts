let apiReady: Promise<void> | undefined;

/** Tải YouTube IFrame Player API chính thức, một lần cho cả app. */
export function loadYouTubeApi(): Promise<void> {
  apiReady ??= new Promise((resolve, reject) => {
    (window as Window & { onYouTubeIframeAPIReady?: () => void }).onYouTubeIframeAPIReady = () =>
      resolve();
    const script = document.createElement('script');
    script.src = 'https://www.youtube.com/iframe_api';
    script.onerror = () => {
      apiReady = undefined;
      script.remove();
      reject(new Error('Could not load the YouTube IFrame API'));
    };
    document.head.append(script);
  });
  return apiReady;
}

export function playerErrorMessage(code: number): string {
  switch (code) {
    case 101:
    case 150:
      // YouTube dùng chung mã này cho nhiều lý do và không cho biết là lý do nào.
      return 'YouTube không cho phát clip này ở đây: chủ clip tắt nhúng, clip giới hạn độ tuổi, bị chặn ở nước bạn, hoặc không còn nữa.';
    case 100:
      return 'Clip này đã bị xoá hoặc đang ở chế độ riêng tư.';
    case 153:
      return 'YouTube không nhận ra trang này nên từ chối phát. Kiểm tra trình duyệt có chặn Referer không.';
    default:
      return 'YouTube không phát được video này.';
  }
}
