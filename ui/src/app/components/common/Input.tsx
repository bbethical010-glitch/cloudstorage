import React, { useState } from 'react';
import { Eye, EyeOff, Search, X } from 'lucide-react';

export interface TextInputProps extends React.InputHTMLAttributes<HTMLInputElement> {
  label?: string;
  error?: string;
  helperText?: string;
  leftIcon?: React.ReactNode;
  rightIcon?: React.ReactNode;
  fullWidth?: boolean;
}

export const TextInput: React.FC<TextInputProps> = ({
  label,
  error,
  helperText,
  leftIcon,
  rightIcon,
  fullWidth = true,
  className = '',
  style,
  id,
  ...props
}) => {
  const inputId = id || (label ? label.toLowerCase().replace(/\s+/g, '-') : undefined);

  return (
    <div style={{ width: fullWidth ? '100%' : 'auto', display: 'flex', flexDirection: 'column', gap: '6px' }}>
      {label && (
        <label
          htmlFor={inputId}
          style={{
            fontSize: '14px',
            fontWeight: 600,
            color: 'var(--esc-ink, #202A35)',
            fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
          }}
        >
          {label}
        </label>
      )}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          backgroundColor: 'var(--esc-surface, #FFFFFF)',
          border: `1.5px solid ${error ? 'var(--esc-alert-red, #E63946)' : 'var(--esc-border, #E5E1D8)'}`,
          borderRadius: 'var(--radius-sm, 8px)',
          padding: '0 12px',
          height: '46px',
          boxShadow: 'var(--shadow-sm)',
          transition: 'border-color 0.2s ease, box-shadow 0.2s ease',
        }}
      >
        {leftIcon && <span style={{ marginRight: '8px', color: 'var(--esc-ink-muted, #6B7280)', display: 'flex' }}>{leftIcon}</span>}
        <input
          id={inputId}
          className={className}
          style={{
            flex: 1,
            border: 'none',
            outline: 'none',
            backgroundColor: 'transparent',
            fontSize: '16px',
            color: 'var(--esc-ink, #202A35)',
            fontFamily: "var(--font-body, 'Inter', sans-serif)",
            width: '100%',
            ...style,
          }}
          {...props}
        />
        {rightIcon && <span style={{ marginLeft: '8px', color: 'var(--esc-ink-muted, #6B7280)', display: 'flex' }}>{rightIcon}</span>}
      </div>
      {error ? (
        <span style={{ fontSize: '12px', color: 'var(--esc-alert-red, #E63946)', fontWeight: 500 }}>{error}</span>
      ) : helperText ? (
        <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>{helperText}</span>
      ) : null}
    </div>
  );
};

export const PasswordInput: React.FC<TextInputProps> = (props) => {
  const [showPassword, setShowPassword] = useState(false);

  return (
    <TextInput
      {...props}
      type={showPassword ? 'text' : 'password'}
      rightIcon={
        <button
          type="button"
          onClick={() => setShowPassword(!showPassword)}
          style={{
            background: 'none',
            border: 'none',
            padding: 0,
            cursor: 'pointer',
            display: 'flex',
            alignItems: 'center',
            color: 'var(--esc-ink-muted, #6B7280)',
          }}
          aria-label={showPassword ? 'Hide password' : 'Show password'}
        >
          {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
        </button>
      }
    />
  );
};

interface SearchBarProps {
  value: string;
  onChange: (e: React.ChangeEvent<HTMLInputElement>) => void;
  onClear?: () => void;
  placeholder?: string;
  style?: React.CSSProperties;
}

export const SearchBar: React.FC<SearchBarProps> = ({
  value,
  onChange,
  onClear,
  placeholder = 'Search files…',
  style,
}) => {
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        border: '1.5px solid var(--esc-border, #E5E1D8)',
        borderRadius: 'var(--radius-full, 9999px)',
        padding: '0 16px',
        height: '42px',
        width: '100%',
        maxWidth: '360px',
        boxShadow: 'var(--shadow-sm)',
        ...style,
      }}
    >
      <Search size={18} color="var(--esc-ink-muted, #6B7280)" style={{ marginRight: '8px', flexShrink: 0 }} />
      <input
        type="text"
        value={value}
        onChange={onChange}
        placeholder={placeholder}
        style={{
          flex: 1,
          border: 'none',
          outline: 'none',
          backgroundColor: 'transparent',
          fontSize: '15px',
          color: 'var(--esc-ink, #202A35)',
          fontFamily: "var(--font-body, 'Inter', sans-serif)",
        }}
      />
      {value && (
        <button
          type="button"
          onClick={onClear}
          style={{
            background: 'none',
            border: 'none',
            padding: 0,
            cursor: 'pointer',
            display: 'flex',
            alignItems: 'center',
            color: 'var(--esc-ink-muted, #6B7280)',
          }}
          aria-label="Clear search"
        >
          <X size={16} />
        </button>
      )}
    </div>
  );
};

interface CodeInputProps {
  value: string;
  onChange: (val: string) => void;
  length?: number;
  label?: string;
  placeholder?: string;
}

export const CodeInput: React.FC<CodeInputProps> = ({
  value,
  onChange,
  label = 'Connect Code',
  placeholder = 'XXXX-XXXX',
}) => {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
      {label && (
        <label
          style={{
            fontSize: '14px',
            fontWeight: 600,
            color: 'var(--esc-ink, #202A35)',
            fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
          }}
        >
          {label}
        </label>
      )}
      <input
        type="text"
        value={value}
        onChange={(e) => onChange(e.target.value.toUpperCase())}
        placeholder={placeholder}
        style={{
          height: '52px',
          backgroundColor: 'var(--esc-surface, #FFFFFF)',
          border: '2px solid var(--esc-midnight, #254B73)',
          borderRadius: 'var(--radius-sm, 8px)',
          textAlign: 'center',
          fontFamily: "var(--font-display, 'Space Grotesk', monospace)",
          fontSize: '22px',
          fontWeight: 700,
          letterSpacing: '3px',
          color: 'var(--esc-midnight, #254B73)',
          outline: 'none',
          width: '100%',
        }}
        autoCapitalize="characters"
        autoCorrect="off"
        spellCheck="false"
      />
    </div>
  );
};
