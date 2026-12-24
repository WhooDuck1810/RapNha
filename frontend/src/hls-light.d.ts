// Bản light bỏ phụ đề, DRM và nhiều track tiếng nên nhẹ hơn, nhưng gói hls.js không kèm type cho nó.
declare module 'hls.js/light' {
  export { default } from 'hls.js';
}
