import { useEffect, useState } from 'react';

const TYPING_PAUSE_MS = 300;

/** Waits for a pause in typing before the value is used for a request. */
export function useDebounced<T>(value: T, delay = TYPING_PAUSE_MS): T {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), delay);
    return () => clearTimeout(timer);
  }, [value, delay]);
  return settled;
}
