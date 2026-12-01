const API_BASE_URL = process.env.NEXT_PUBLIC_API_URL || 'http://localhost:8080/api';

export interface ApiError {
  status: number;
  message: string;
  fieldErrors?: Record<string, string>;
}

export async function apiFetch<T>(
  endpoint: string,
  options: RequestInit = {}
): Promise<T> {
  const res = await fetch(`${API_BASE_URL}${endpoint}`, {
    ...options,
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {}),
    },
  });

  if (!res.ok) {
    let errorBody: Partial<ApiError> = {};
    try {
      errorBody = await res.json();
    } catch {
      // fallback
    }
    throw {
      status: res.status,
      message: errorBody.message || 'An unexpected error occurred',
      fieldErrors: errorBody.fieldErrors,
    } as ApiError;
  }

  if (res.status === 204) {
    return undefined as T;
  }

  return res.json() as Promise<T>;
}
