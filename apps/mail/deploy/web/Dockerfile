# Wouah Mail, web test version (Gmail + Google Contacts) for the Google review.
# Dokploy (Compose): apps/mail/deploy/web/docker-compose.yml, context = repository root
# (npm workspaces: the app needs the root lockfile and packages/core).
FROM node:22-bookworm-slim AS build
WORKDIR /app
COPY package.json package-lock.json ./
COPY apps/mail/package.json ./apps/mail/
COPY packages/core/package.json ./packages/core/
COPY patches ./patches
RUN npm ci --no-audit --no-fund
COPY . .
# OAuth client of type « Web application » (Google Cloud, same project as the app).
ARG EXPO_PUBLIC_GMAIL_WEB_CLIENT_ID
ENV EXPO_PUBLIC_GMAIL_WEB_CLIENT_ID=$EXPO_PUBLIC_GMAIL_WEB_CLIENT_ID
RUN test -n "$EXPO_PUBLIC_GMAIL_WEB_CLIENT_ID" || (echo "EXPO_PUBLIC_GMAIL_WEB_CLIENT_ID is required" && exit 1)
WORKDIR /app/apps/mail
RUN npx expo export --platform web --output-dir dist

FROM nginx:1.27-alpine
COPY apps/mail/deploy/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/apps/mail/dist /usr/share/nginx/html
EXPOSE 80
