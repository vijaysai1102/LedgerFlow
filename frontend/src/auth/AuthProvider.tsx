import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, refreshSession, setAccessToken, setSessionLostHandler } from '../api/client';
import type { Session, UserProfile } from '../api/types';
import { AuthContext } from './AuthContext';

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<UserProfile | null>(null);
  const [isRestoring, setIsRestoring] = useState(true);

  const forgetSession = useCallback(() => {
    setAccessToken(null);
    setUser(null);
    // The next person on this device must not see cached balances.
    queryClient.clear();
  }, [queryClient]);

  useEffect(() => {
    let isCurrent = true;
    setSessionLostHandler(forgetSession);
    refreshSession()
      .then((session) => isCurrent && setUser(session?.user ?? null))
      .catch(() => isCurrent && setUser(null))
      .finally(() => isCurrent && setIsRestoring(false));
    return () => {
      isCurrent = false;
    };
  }, [forgetSession]);

  const signIn = useCallback((session: Session) => {
    queryClient.clear();
    setAccessToken(session.accessToken);
    setUser(session.user);
  }, [queryClient]);

  const signOut = useCallback(async () => {
    try {
      await api('/auth/logout', { method: 'POST', keepalive: true });
    } finally {
      forgetSession();
    }
  }, [forgetSession]);

  const state = useMemo(
    () => ({ user, isRestoring, signIn, signOut, updateUser: setUser }),
    [user, isRestoring, signIn, signOut],
  );
  return <AuthContext value={state}>{children}</AuthContext>;
}
