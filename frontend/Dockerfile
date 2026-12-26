# Builds the static files and packs them together with nginx. Needs the additional build context "nginx"
# (infrastructure/nginx), which infrastructure/app.yaml supplies. Run the tests first, as in backend/Dockerfile.

FROM node:24.24.0-alpine3.24 AS build
WORKDIR /build
COPY .npmrc package.json package-lock.json ./
# The cache stays on the building computer and is not part of any image.
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
# Exactly the files that .dockerignore lets through. This stage is not shipped, but it stays in the build cache.
COPY . .
# Everything in dist/ is public. Never pass a secret to this build.
RUN npm run build

FROM nginx:1.30.9-alpine3.24-slim
# Fixes that Alpine published after the base image was built. CI scans the result.
RUN apk upgrade --no-cache
COPY --from=nginx nginx.conf /etc/nginx/nginx.conf
# Not the default folder, which contains pages of nginx.
COPY --from=build /build/dist /srv/cun
USER nginx
EXPOSE 8080
# Only nginx and the static files. The page must also open while the backend is down.
HEALTHCHECK --interval=30s --timeout=3s --retries=2 --start-period=10s --start-interval=1s \
  CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/"]
# Without the start scripts of the image, which would edit the configuration.
ENTRYPOINT ["nginx"]
