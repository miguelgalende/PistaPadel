const { createProxyMiddleware } = require("http-proxy-middleware");

module.exports = function configurarProxy(app) {
  app.use(createProxyMiddleware("/api", { target: process.env.PISTA_API_PROXY || "http://127.0.0.1:8191" }));
};
