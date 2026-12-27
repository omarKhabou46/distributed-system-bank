export const environment = {
  production: false,
  // Real API Gateway port configured in the existing services (Accounts, Customers, Chat)
  apiGatewayUrl: 'http://localhost:8058',
  // Existing credit-service port configured in CreditsService
  creditServiceUrl: 'http://localhost:8060',
  keycloak: {
    url: 'http://localhost:8080',
    realm: 'bank-realm',
    clientId: 'bank-client',
  },
} as const;

/**
 * Single source of truth for backend base URLs that should receive
 * the Keycloak Bearer token from the HTTP interceptor.
 */
export const PROTECTED_API_BASE_URLS: readonly string[] = [
  environment.apiGatewayUrl,
  environment.creditServiceUrl,
];
