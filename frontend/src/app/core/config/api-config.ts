import { environment } from '../../../environments/environment';

/**
 * Base URL of the backend API. Every service builds its endpoint URLs from
 * this constant. The value depends on the build: http://localhost:8080/api/v1
 * for ng serve, the relative /api/v1 for the production image (see
 * src/environments/).
 */
export const API_BASE_URL = environment.apiBaseUrl;
