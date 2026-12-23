import { QueryClient } from '@tanstack/react-query';
import { ApiError } from '../api/client';

const STALE_AFTER_MS = 10_000;
const MAXIMUM_RETRIES = 2;

export function createQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: STALE_AFTER_MS,
        // A 4xx answer will not change by asking again.
        retry: (failures, error) => !(error instanceof ApiError && error.status < 500) && failures < MAXIMUM_RETRIES,
      },
    },
  });
}
