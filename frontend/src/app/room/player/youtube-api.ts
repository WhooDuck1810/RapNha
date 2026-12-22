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

/** Giá trị của YT.PlayerState, để dùng được trước khi API tải xong. */
export const PlayerState = {
  unstarted: -1,
  ended: 0,
  playing: 1,
  paused: 2,
  buffering: 3,
  cued: 5,
} as const;

export function playerErrorMessage(code: number): string {
  switch (code) {
    case 101:
    case 150:
      // YouTube dùng chung mã này cho video tắt nhúng và video không tồn tại.
      return 'Video này không phát được ngoài YouTube: chủ video đã tắt nhúng, hoặc video không còn. Bạn chọn video khác nhé.';
    case 100:
      return 'Video này đã bị xoá hoặc đang ở chế độ riêng tư.';
    case 153:
      return 'YouTube không nhận ra trang này nên từ chối phát. Kiểm tra trình duyệt có chặn Referer không.';
    default:
      return 'YouTube không phát được video này.';
  }
}
