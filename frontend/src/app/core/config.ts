import { AuthConfig } from 'angular-oauth2-oidc';

/**
 * Enderecos da API em desenvolvimento. Com o Compose (ou o kind) no ar e os
 * servicos expostos em localhost:8080/8081, e o dev server do Angular em
 * localhost:4200 (por isso o CORS nos servicos).
 */
export const API_URLS = {
  accounts: 'http://localhost:8080',
  notifications: 'http://localhost:8081',
};

/**
 * Cliente publico do Keycloak para o SPA (Authorization Code + PKCE).
 * O client nao tem segredo: em SPA nada e secreto, por isso PKCE e a
 * protecao contra interceptacao do code.
 */
export const authConfig: AuthConfig = {
  issuer: 'http://localhost:8082/realms/minibanco',
  clientId: 'minibanco-web',
  redirectUri: window.location.origin + '/',
  postLogoutRedirectUri: window.location.origin + '/',
  responseType: 'code',
  scope: 'openid profile email',
  // Keycloak local roda em HTTP; em producao seria HTTPS e esta linha sairia.
  requireHttps: false,
};
