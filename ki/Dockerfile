# syntax=docker/dockerfile:1
# Prototyp (#86): Claude Code im Container, zieht Artikeltext für Questlog heraus.
FROM node:22-bookworm-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends chromium curl ca-certificates fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/* \
 && npm install -g @anthropic-ai/claude-code@2.1.353 \
 && useradd -m -u 1001 ki
WORKDIR /opt/ki
COPY package.json package-lock.json ./
RUN npm ci --omit=dev
# Alle Prompts mitnehmen; ein vergessener kostet den Start (clean.md fehlte schon einmal).
COPY server.mjs *.md ./
COPY tools tools
USER ki
ENV PORT=8090 DISABLE_AUTOUPDATER=1 CHROMIUM_PATH=/usr/bin/chromium
EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s CMD curl -fsS http://localhost:8090/health || exit 1
CMD ["node", "server.mjs"]
