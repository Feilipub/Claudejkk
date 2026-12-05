# AI Dev Studio in a container: this is the kernel-level isolation layer.
# Agents and project commands can reach only what exists inside this container
# and the /data volume, never the host's personal files.
FROM node:22-bookworm-slim

RUN apt-get update \
 && apt-get install -y --no-install-recommends git ca-certificates unzip zip python3 python3-pip python3-venv openssh-client \
 && rm -rf /var/lib/apt/lists/*

# Claude Code is the default agent engine. Log in once inside the container:
#   docker compose exec studio claude      (then /login)
RUN npm install -g @anthropic-ai/claude-code

RUN useradd -m -u 10001 studio
WORKDIR /opt/ai-dev-studio
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY server ./server
COPY web ./web

ENV STUDIO_HOME=/data STUDIO_HOST=0.0.0.0 STUDIO_PORT=4780 STUDIO_IN_CONTAINER=1
RUN mkdir -p /data && chown studio:studio /data
USER studio
VOLUME /data
EXPOSE 4780
CMD ["node", "server/index.js"]
