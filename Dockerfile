# syntax=docker/dockerfile:1.7

FROM node:22-bookworm-slim AS source

WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

# Copy only project inputs required by Vinext. In particular, local .env files,
# .git, exports and Wrangler state never enter an image layer.
COPY .openai ./.openai
COPY app ./app
COPY db ./db
COPY drizzle ./drizzle
COPY lib ./lib
COPY public ./public
COPY worker ./worker
COPY drizzle.config.ts next-env.d.ts next.config.ts postcss.config.mjs tsconfig.json vite.config.ts ./

RUN mkdir -p /app/.wrangler && chown -R node:node /app

FROM source AS build-check

RUN npm run build

FROM source AS development

ENV NODE_ENV=development \
    PORT=3000

USER node
EXPOSE 3000

# Deliberately a local-development container: the Cloudflare Vite plugin injects
# the local D1 binding. See README.md before considering a production container.
CMD ["npm", "run", "dev", "--", "-H", "0.0.0.0", "-p", "3000"]

