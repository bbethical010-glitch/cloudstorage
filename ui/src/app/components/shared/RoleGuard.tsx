import React from 'react';
import { useAuth } from '../web/hooks/useAuth';

interface RoleGuardProps {
  allowedRoles: string[];
  children: React.ReactNode;
}

export const RoleGuard: React.FC<RoleGuardProps> = ({ allowedRoles, children }) => {
  const { user } = useAuth();
  
  if (!user || !user.role) return null;
  
  if (allowedRoles.includes(user.role)) {
    return <>{children}</>;
  }
  
  return null;
};
