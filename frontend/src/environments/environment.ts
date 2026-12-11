/**
 * Production build (Docker image / server): the frontend's own nginx serves
 * the app and forwards /api/ to the backend container, so the API is always
 * on the same origin - no hostname, no CORS.
 */
export const environment = {
  apiBaseUrl: '/api/v1',
};
