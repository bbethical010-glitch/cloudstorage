/**
 * Graphite Signal controls for the web console and share page (G1): buttons, icon buttons, text fields,
 * switches, checkboxes and segmented choices. Colours come only from gs-* theme utilities.
 */
import React, { useId } from 'react';
import { AppIcon, type IconName } from './AppIcon';

export type ButtonVariant = 'primary' | 'secondary' | 'tertiary' | 'signal' | 'destructive' | 'quiet-destructive';
export type ButtonSize = 'md' | 'sm';

/** Red is rare: `primary` is the page's one main action; `destructive` deletes, revokes or removes. */
export const buttonClasses: Record<ButtonVariant, string> = {
  primary: 'gs-press bg-gs-primary text-gs-on-primary border-2 border-gs-outline hover:bg-gs-primary-hover active:bg-gs-primary-pressed',
  secondary: 'bg-gs-surface text-gs-text border-2 border-gs-outline hover:bg-gs-surface-2 active:bg-gs-surface-3',
  tertiary: 'bg-transparent text-gs-text border-2 border-transparent hover:bg-gs-surface-2 active:bg-gs-surface-3',
  signal: 'gs-press bg-gs-secondary text-gs-on-secondary border-2 border-gs-outline hover:bg-gs-secondary-hover',
  destructive: 'gs-press bg-gs-error-fill text-gs-on-error border-2 border-gs-outline hover:bg-gs-error-fill-hover',
  'quiet-destructive': 'bg-transparent text-gs-error border-2 border-gs-error hover:bg-gs-error-bg',
};

const sizeClasses: Record<ButtonSize, string> = {
  md: 'h-11 px-4 text-[15px] gap-2',
  sm: 'h-9 px-3 text-sm gap-1.5',
};

const disabledClasses =
  'disabled:bg-gs-surface-3 disabled:text-gs-text-disabled disabled:border-gs-border-strong disabled:border-dashed disabled:cursor-not-allowed disabled:hover:bg-gs-surface-3';

type ButtonProps = React.ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant;
  size?: ButtonSize;
  icon?: IconName;
  /** Keeps the label, shows a spinner and blocks clicks while work is in flight. */
  loading?: boolean;
};

export const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant = 'secondary', size = 'md', icon, loading = false, disabled, className, children, type, ...rest },
  ref,
) {
  return (
    <button
      ref={ref}
      type={type ?? 'button'}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      className={[
        'inline-flex items-center justify-center rounded-gs-button font-headline font-semibold whitespace-nowrap',
        // .gs-press brings its own transition (the press into the shadow).
        variant === 'primary' || variant === 'signal' || variant === 'destructive' ? '' : 'transition-colors',
        'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus',
        buttonClasses[variant], sizeClasses[size], disabledClasses, className,
      ].filter(Boolean).join(' ')}
      {...rest}
    >
      {loading ? (
        <span aria-hidden="true" className="inline-block w-3.5 h-3.5 rounded-full border-2 border-current border-r-transparent motion-safe:animate-spin" />
      ) : icon ? (
        <AppIcon name={icon} size={size === 'sm' ? 16 : 18} />
      ) : null}
      {children}
    </button>
  );
});

type IconButtonProps = Omit<React.ButtonHTMLAttributes<HTMLButtonElement>, 'children'> & {
  icon: IconName;
  /** Required accessible name (icon-only controls have no visible text). */
  label: string;
  tone?: 'default' | 'danger';
};

export const IconButton = React.forwardRef<HTMLButtonElement, IconButtonProps>(function IconButton(
  { icon, label, tone = 'default', className, type, ...rest },
  ref,
) {
  return (
    <button
      ref={ref}
      type={type ?? 'button'}
      aria-label={label}
      title={label}
      className={[
        'inline-flex items-center justify-center w-9 h-9 rounded-gs-button transition-colors',
        'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus',
        tone === 'danger' ? 'text-gs-error hover:bg-gs-error-bg' : 'text-gs-text hover:bg-gs-surface-2',
        'disabled:text-gs-text-disabled disabled:cursor-not-allowed disabled:hover:bg-transparent',
        className,
      ].filter(Boolean).join(' ')}
      {...rest}
    >
      <AppIcon name={icon} size={18} />
    </button>
  );
});

type TextFieldProps = Omit<React.InputHTMLAttributes<HTMLInputElement>, 'size'> & {
  label: string;
  helper?: string;
  error?: string;
  icon?: IconName;
  trailing?: React.ReactNode;
};

/** Label above, 6 px radius, 2 px outline; a focus ring outside it on focus; the outline turns red with a message on error. */
export const TextField = React.forwardRef<HTMLInputElement, TextFieldProps>(function TextField(
  { label, helper, error, icon, trailing, id, disabled, className, ...rest },
  ref,
) {
  const autoId = useId();
  const inputId = id ?? `gs-field-${autoId}`;
  const describedBy = error ? `${inputId}-error` : helper ? `${inputId}-helper` : undefined;
  return (
    <div className={['flex flex-col gap-1.5', className].filter(Boolean).join(' ')}>
      <label htmlFor={inputId} className={`font-headline text-sm font-semibold ${disabled ? 'text-gs-text-disabled' : 'text-gs-text'}`}>
        {label}
      </label>
      <div
        className={[
          'flex items-center gap-2 h-11 px-3 rounded-gs-input transition-colors',
          disabled
            ? 'bg-gs-surface-3 border-2 border-dashed border-gs-border-strong'
            : error
              ? 'bg-gs-surface border-2 border-gs-error'
              : 'bg-gs-surface border-2 border-gs-outline',
          'focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-gs-focus',
        ].join(' ')}
      >
        {icon && <AppIcon name={icon} size={16} className="text-gs-text-2" />}
        <input
          ref={ref}
          id={inputId}
          disabled={disabled}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy}
          className="flex-1 min-w-0 bg-transparent outline-none text-sm text-gs-text placeholder:text-gs-text-3 disabled:text-gs-text-disabled"
          {...rest}
        />
        {trailing}
      </div>
      {error ? (
        <p id={`${inputId}-error`} className="flex items-center gap-1 text-xs text-gs-error">
          <AppIcon name="circle-alert" size={14} />
          {error}
        </p>
      ) : helper ? (
        <p id={`${inputId}-helper`} className="text-xs text-gs-text-2">{helper}</p>
      ) : null}
    </div>
  );
});

type SwitchProps = {
  label: string;
  checked: boolean;
  onChange: (checked: boolean) => void;
  description?: string;
  disabled?: boolean;
};

export const Switch: React.FC<SwitchProps> = ({ label, checked, onChange, description, disabled }) => {
  const id = useId();
  return (
    <div className="flex items-center justify-between gap-4 min-h-11">
      <div className="flex flex-col">
        <span id={`${id}-label`} className={`text-sm ${disabled ? 'text-gs-text-disabled' : 'text-gs-text'}`}>{label}</span>
        {description && <span id={`${id}-desc`} className="text-xs text-gs-text-2">{description}</span>}
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-labelledby={`${id}-label`}
        aria-describedby={description ? `${id}-desc` : undefined}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={[
          'relative inline-flex h-6 w-11 shrink-0 items-center rounded-full border-2 transition-colors',
          'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus',
          checked ? 'bg-gs-primary border-gs-outline' : 'bg-gs-surface-2 border-gs-outline',
          'disabled:opacity-60 disabled:cursor-not-allowed',
        ].join(' ')}
      >
        <span
          aria-hidden="true"
          className={`inline-block h-4 w-4 rounded-full transition-transform ${checked ? 'translate-x-[21px] bg-gs-on-primary' : 'translate-x-[3px] bg-gs-outline'}`}
        />
      </button>
    </div>
  );
};

type CheckboxProps = { label: string; checked: boolean; onChange: (checked: boolean) => void; disabled?: boolean };

export const Checkbox: React.FC<CheckboxProps> = ({ label, checked, onChange, disabled }) => (
  <label className={`inline-flex items-center gap-2 min-h-11 text-sm ${disabled ? 'text-gs-text-disabled' : 'text-gs-text'}`}>
    <input
      type="checkbox"
      checked={checked}
      disabled={disabled}
      onChange={(e) => onChange(e.target.checked)}
      className="w-[18px] h-[18px] accent-gs-primary"
    />
    {label}
  </label>
);

type SegmentedProps<T extends string> = {
  label: string;
  options: ReadonlyArray<{ value: T; label: string; icon?: IconName }>;
  value: T;
  onChange: (value: T) => void;
};

/** Radio group drawn as joined segments; mustard marks the chosen one. Arrow keys move the choice, as for native radios. */
export function Segmented<T extends string>({ label, options, value, onChange }: SegmentedProps<T>) {
  const refs = React.useRef<Array<HTMLButtonElement | null>>([]);
  const onKey = (event: React.KeyboardEvent, index: number) => {
    const delta = event.key === 'ArrowRight' || event.key === 'ArrowDown' ? 1 : event.key === 'ArrowLeft' || event.key === 'ArrowUp' ? -1 : 0;
    if (!delta) return;
    event.preventDefault();
    const next = (index + delta + options.length) % options.length;
    onChange(options[next].value);
    refs.current[next]?.focus();
  };
  return (
    <div role="radiogroup" aria-label={label} className="grid divide-x-2 divide-gs-outline overflow-clip rounded-gs-button border-2 border-gs-outline bg-gs-surface" style={{ gridTemplateColumns: `repeat(${options.length}, minmax(0, 1fr))` }}>
      {options.map((option, index) => {
        const selected = option.value === value;
        return (
          <button
            key={option.value}
            ref={(el) => { refs.current[index] = el; }}
            type="button"
            role="radio"
            aria-checked={selected}
            tabIndex={selected ? 0 : -1}
            onClick={() => onChange(option.value)}
            onKeyDown={(event) => onKey(event, index)}
            className={[
              'inline-flex items-center justify-center gap-1.5 min-h-10 px-3 text-[15px] font-semibold transition-colors',
              // Inside: the group clips its corners.
              'focus-visible:outline-3 focus-visible:-outline-offset-3 focus-visible:outline-gs-focus',
              selected
                ? 'bg-gs-secondary text-gs-on-secondary'
                : 'bg-gs-surface text-gs-text hover:bg-gs-surface-2',
            ].join(' ')}
          >
            {option.icon && <AppIcon name={option.icon} size={16} />}
            {option.label}
          </button>
        );
      })}
    </div>
  );
}
