import axios, { type AxiosError, type AxiosRequestConfig } from 'axios'

/** One axios instance for every generated call. Session is an HttpOnly cookie, so credentials are sent. */
export const http = axios.create({ baseURL: '/', withCredentials: true })

http.interceptors.response.use(
  (res) => res,
  (error: AxiosError) => {
    // Expired session: let the router guard send the user to /login (login/register themselves return 401 for bad credentials)
    if (error.response?.status === 401 && !error.config?.url?.includes('/auth/')) {
      window.dispatchEvent(new Event('auth:unauthorized'))
    }
    return Promise.reject(error)
  },
)

/** Orval mutator: generated hooks call this and receive the response body. */
export const apiClient = <T>(config: AxiosRequestConfig, options?: AxiosRequestConfig): Promise<T> =>
  http({ ...config, ...options }).then(({ data }) => data)

// Orval uses these to type `error` in useQuery/useMutation
export type ErrorType<E> = AxiosError<E>
export type BodyType<B> = B
