export class ApiError extends Error {
  status: number;
  constructor(status: number, statusText: string) {
    super(`HTTP ${status}: ${statusText}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

export async function fetchJson<T>(url: string, options: RequestInit = {}): Promise<T> {
  const token = sessionStorage.getItem('node_session_token');
  const headers: Record<string, string> = {
    ...options.headers as Record<string, string>,
    'Accept': 'application/json',
    'X-Requested-With': 'XMLHttpRequest'
  };
  
  if (token) {
    headers['X-Session-Token'] = token;
  }

  const response = await fetch(url, { ...options, headers });

  if (!response.ok) {
    throw new ApiError(response.status, response.statusText);
  }

  const contentType = response.headers.get('content-type');
  if (!contentType || !contentType.includes('application/json')) {
    // This is the CRITICAL fix for the route intercept issue
    console.error("EXPECTED JSON, GOT HTML/OTHER. Route likely intercepted by SPA catch-all.", { url });
    throw new Error("Malformed response: Expected JSON but received HTML. Ensure API routes are registered before catch-all.");
  }

  return response.json();
}
