export class ApiError extends Error {
  status: number;
  constructor(status: number, statusText: string) {
    super(`HTTP ${status}: ${statusText}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

export async function consoleFetch(url: string, options: RequestInit = {}): Promise<Response> {
  const token = sessionStorage.getItem('node_session_token');
  const headers: Record<string, string> = {
    ...(options.headers as Record<string, string> || {})
  };
  
  if (token && token.trim().length > 0) {
    headers['X-Session-Token'] = token;
  }

  const response = await fetch(url, { ...options, headers });

  if (response.status === 401 || response.status === 410) {
    sessionStorage.clear();
    window.dispatchEvent(new CustomEvent('session-expired'));
  } else if (response.status === 507) {
    throw new Error('INSUFFICIENT_STORAGE');
  }

  return response;
}
