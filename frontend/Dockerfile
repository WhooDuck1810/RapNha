FROM --platform=$BUILDPLATFORM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Caddy điền đường dẫn thật lúc trả trang, nên một image dùng được cho mọi đường dẫn.
RUN npx ng build && sed -i 's#<base href="/"[^>]*>#<base href="{{env "BASE_PATH"}}/">#' dist/frontend/browser/index.html \
	&& grep -q 'env "BASE_PATH"' dist/frontend/browser/index.html

FROM caddy:2.11.9-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist/frontend/browser /srv
USER 10001:10001
EXPOSE 8080
