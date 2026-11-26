FROM caddy:2.11.4-alpine

RUN addgroup -S -g 10001 caddy \
    && adduser -S -D -H -u 10001 -G caddy caddy \
    && setcap -r /usr/bin/caddy

COPY Caddyfile /etc/caddy/Caddyfile
COPY build/install/browser /usr/share/caddy

EXPOSE 8080

USER 10001:10001
