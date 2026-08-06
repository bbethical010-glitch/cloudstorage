import React from 'react';
import { useAuth } from '../web/hooks/useAuth';

interface PermissionButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  requiredRole?: string[];
  requiredPermission?: string;
  tooltipText?: string;
}

export const PermissionButton: React.FC<PermissionButtonProps> = ({ 
  requiredRole, 
  requiredPermission, 
  tooltipText,
  children,
  ...props 
}) => {
  const { user } = useAuth();
  
  let hasAccess = true;
  if (user) {
    if (requiredRole && (!user.role || !requiredRole.includes(user.role))) {
      hasAccess = false;
    }
    if (requiredPermission && (!user.permissions || !user.permissions.includes(requiredPermission))) {
      hasAccess = false;
    }
  } else {
    hasAccess = false;
  }

  return (
    <button 
      {...props} 
      disabled={!hasAccess || props.disabled}
      title={!hasAccess ? (tooltipText || "You do not have permission for this action") : props.title}
      className={`${props.className || ''} ${!hasAccess ? 'opacity-50 cursor-not-allowed' : ''}`}
    >
      {children}
    </button>
  );
};
