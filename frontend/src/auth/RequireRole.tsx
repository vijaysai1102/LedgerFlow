import { Navigate, Outlet, useLocation } from 'react-router-dom';
import type { Role } from '../api/types';
import { homePathFor, useAuth } from './AuthContext';

/** Hides screens a user cannot use. The API enforces the same rules on its own. */
export function RequireRole({ anyOf }: { anyOf?: Role[] }) {
  const { user, isRestoring } = useAuth();
  const location = useLocation();
  if (isRestoring) {
    return <p role="status" className="p-8 text-muted">Restoring your session…</p>;
  }
  if (!user) return <Navigate to="/login" state={{ from: location.pathname }} replace />;
  if (anyOf && !anyOf.some((role) => user.roles.includes(role))) {
    return <Navigate to={homePathFor(user.roles)} replace />;
  }
  return <Outlet />;
}
