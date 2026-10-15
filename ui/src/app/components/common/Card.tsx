import React from 'react';

export interface CardProps extends React.HTMLAttributes<HTMLDivElement> {
  variant?: 'default' | 'flat' | 'interactive';
  padding?: 'none' | 'sm' | 'md' | 'lg';
  radius?: 'sm' | 'md' | 'lg';
}

export const Card: React.FC<CardProps> = ({
  children,
  variant = 'default',
  padding = 'md',
  radius = 'md',
  className = '',
  style,
  ...props
}) => {
  const getPadding = () => {
    switch (padding) {
      case 'none': return '0';
      case 'sm': return '12px';
      case 'lg': return '28px';
      case 'md':
      default: return '20px';
    }
  };

  const getRadius = () => {
    switch (radius) {
      case 'sm': return 'var(--radius-sm, 8px)';
      case 'lg': return 'var(--radius-lg, 24px)';
      case 'md':
      default: return 'var(--radius-md, 16px)';
    }
  };

  const baseStyle: React.CSSProperties = {
    backgroundColor: 'var(--esc-surface, #FFFFFF)',
    border: '1.5px solid var(--esc-border, #E5E1D8)',
    borderRadius: getRadius(),
    padding: getPadding(),
    boxShadow: variant === 'flat' ? 'none' : 'var(--shadow-sm)',
    transition: 'transform 0.15s cubic-bezier(0.34, 1.56, 0.64, 1), box-shadow 0.15s ease',
    ...style,
  };

  const interactiveClass = variant === 'interactive' ? 'pressable' : '';

  return (
    <div
      className={`${interactiveClass} ${className}`}
      style={baseStyle}
      {...props}
    >
      {children}
    </div>
  );
};
