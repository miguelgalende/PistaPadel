FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY public public
COPY src src
ARG REACT_APP_ENTIDAD_TITULAR
ARG REACT_APP_AVISO_LEGAL_URL
ARG REACT_APP_PRIVACIDAD_URL
ARG REACT_APP_ACCESIBILIDAD_URL
RUN npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/build /usr/share/nginx/html
