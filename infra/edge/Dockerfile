FROM node:26.15.1-bookworm-slim@sha256:91800df00693b328158b9ed5ed77eb28d63afdba500fed37789eed57dc17e214 AS node
FROM jc21/nginx-proxy-manager@sha256:d2af7b6fd844a03d20a4db93d0ec78391d66a87d71682ea84865bbb2493ad7de
COPY --from=node /usr/local/bin/node /usr/bin/node
RUN test "$(node --version)" = v26.15.1
