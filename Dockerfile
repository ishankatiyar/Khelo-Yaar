FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
ARG NEXT_PUBLIC_BATTLE_API_URL
ARG NEXT_PUBLIC_BATTLE_WS_URL
ENV NEXT_PUBLIC_BATTLE_API_URL=$NEXT_PUBLIC_BATTLE_API_URL
ENV NEXT_PUBLIC_BATTLE_WS_URL=$NEXT_PUBLIC_BATTLE_WS_URL
ENV NEXT_TELEMETRY_DISABLED=1
RUN npm run build

FROM node:22-alpine AS runtime
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1
COPY --from=build --chown=node:node /app/package.json /app/package-lock.json ./
RUN npm ci && npm cache clean --force
COPY --from=build --chown=node:node /app/.next ./.next
COPY --from=build --chown=node:node /app/public ./public
COPY --from=build --chown=node:node /app/next.config.ts ./next.config.ts
USER node
EXPOSE 3000
CMD ["npm", "run", "start", "--", "--hostname", "0.0.0.0"]
