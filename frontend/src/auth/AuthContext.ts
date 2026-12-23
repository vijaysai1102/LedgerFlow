import { createContext, useContext } from 'react';
import type { Role, Session, UserProfile } from '../api/types';

export interface AuthState {
  user: UserProfile | null;
  isRestoring: boolean;
  signIn: (session: Session) => void;
  signOut: () => Promise<void>;
  updateUser: (user: UserProfile) => void;
}

export const AuthContext = createContext<AuthState | null>(null);

export function useAuth(): AuthState {
  const state = useContext(AuthContext);
  if (!state) throw new Error('useAuth must be used inside AuthProvider');
  return state;
}

export function homePathFor(roles: Role[]): string {
  if (roles.includes('ADMIN')) return '/admin';
  if (roles.includes('AUDITOR')) return '/audit/logs';
  return '/';
}
