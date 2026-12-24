import { existsSync } from 'node:fs';
import { loadEnvFile } from 'node:process';
import { fileURLToPath } from 'node:url';

// Dùng chung file .env ở thư mục gốc với backend, để hai bên luôn cùng một port.
const envFile = fileURLToPath(new URL('../.env', import.meta.url));
if (existsSync(envFile)) {
  loadEnvFile(envFile);
}

const target = `http://127.0.0.1:${process.env.BACKEND_PORT ?? 8080}`;

// xfwd gửi IP thật của người dùng qua X-Forwarded-For, backend cần để rate limit.
export default {
  '/api': { target, xfwd: true },
  // Hai bước đăng nhập Google do Spring Security xử lý
  '/oauth2': { target, xfwd: true },
  '/login/oauth2': { target, xfwd: true },
  '/ws': { target, ws: true, xfwd: true },
};
