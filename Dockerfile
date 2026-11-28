# Static routes page + prebuilt tiles, served by nginx. Build the tiles first (run NflRoutesMain).
FROM nginx:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY viewer/routes /usr/share/nginx/html/routes
