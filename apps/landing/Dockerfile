# Site Wouah Mail (MailYo) : fichiers statiques servis par nginx.
# Contexte de build = apps/landing (Dokploy : Build Path « / », Docker File « apps/landing/Dockerfile », Context « apps/landing »).
FROM nginx:1.27-alpine
RUN rm -rf /usr/share/nginx/html/*
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY index.html confidentialite.html conditions.html privacy.html terms.html styles.css /usr/share/nginx/html/
COPY assets /usr/share/nginx/html/assets
EXPOSE 80
