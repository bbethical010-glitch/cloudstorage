import React from 'react';

export interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'ghost' | 'danger' | 'outline';
  size?: 'sm' | 'md' | 'lg';
  fullWidth?: boolean;
  icon?: React.ReactNode;
  iconRight?: React.ReactNode;
}

export const Button: React.FC<ButtonProps> = ({
  children,
  variant = 'primary',
  size = 'md',
  fullWidth = false,
  icon,
  iconRight,
  className = '',
  disabled,
  style,
  ...props
}) => {
  const getVariantStyles = (): React.CSSProperties => {
    switch (variant) {
      case 'secondary':
        return {
          backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
          color: 'var(--esc-midnight, #254B73)',
          border: '1px solid transparent',
        };
      case 'ghost':
        return {
          backgroundColor: 'transparent',
          color: 'var(--esc-midnight, #254B73)',
          border: '1px solid transparent',
        };
      case 'danger':
        return {
          backgroundColor: 'var(--esc-alert-red, #E63946)',
          color: '#FFFFFF',
          border: '1px solid transparent',
        };
      case 'outline':
        return {
          backgroundColor: 'var(--esc-surface, #FFFFFF)',
          color: 'var(--esc-midnight, #254B73)',
          border: '1.5px solid var(--esc-border, #E5E1D8)',
        };
      case 'primary':
      default:
        return {
          backgroundColor: 'var(--esc-midnight, #254B73)',
          color: '#FFFFFF',
          border: '1px solid transparent',
        };
    }
  };

  const getSizeStyles = (): React.CSSProperties => {
    switch (size) {
      case 'sm':
        return {
          height: '36px',
          padding: '0 14px',
          fontSize: '14px',
          borderRadius: 'var(--radius-sm, 8px)',
        };
      case 'lg':
        return {
          height: '52px',
          padding: '0 24px',
          fontSize: '17px',
          borderRadius: 'var(--radius-md, 16px)',
        };
      case 'md':
      default:
        return {
          height: '44px',
          padding: '0 20px',
          fontSize: '15px',
          borderRadius: 'var(--radius-sm, 8px)',
        };
    }
  };

  const baseStyle: React.CSSProperties = {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    gap: '8px',
    fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
    fontWeight: 600,
    cursor: disabled ? 'not-allowed' : 'pointer',
    opacity: disabled ? 0.5 : 1,
    width: fullWidth ? '100%' : 'auto',
    minHeight: '44px', // WCAG 44/48px accessibility minimum
    boxShadow: variant === 'primary' ? 'var(--shadow-sm)' : 'none',
    ...getSizeStyles(),
    ...getVariantStyles(),
    ...style,
  };

  return (
    <button
      className={`pressable ${className}`}
      disabled={disabled}
      style={baseStyle}
      {...props}
    >
      {icon && <span style={{ display: 'flex', alignItems: 'center' }}>{icon}</span>}
      {children}
      {iconRight && <span style={{ display: 'flex', alignItems: 'center' }}>{iconRight}</span>}
    </button>
  );
};
