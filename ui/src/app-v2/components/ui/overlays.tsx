/**
 * Graphite Signal overlays (G1): modal dialog, context menu and tooltip. Keyboard behaviour follows the WAI-ARIA
 * patterns: dialogs trap focus, close on Escape and return focus; menus use arrow keys; tooltips show on hover
 * and focus. Floating surfaces are the only places with a shadow.
 */
import React, { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { AppIcon, type IconName } from './AppIcon';
import { Button, IconButton } from './controls';

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

export const Dialog: React.FC<{
  open: boolean;
  title: string;
  description?: string;
  onClose: () => void;
  icon?: IconName;
  tone?: 'default' | 'destructive';
  /** Action buttons; put the confirming action last. */
  actions: React.ReactNode;
  /** While true, Escape and the backdrop cannot close the dialog (an operation is in flight). */
  busy?: boolean;
  children?: React.ReactNode;
}> = ({ open, title, description, onClose, icon, tone = 'default', actions, busy = false, children }) => {
  const titleId = useId();
  const descId = useId();
  const panel = useRef<HTMLDivElement>(null);
  const opener = useRef<Element | null>(null);

  useLayoutEffect(() => {
    if (!open) return undefined;
    opener.current = document.activeElement;
    const first = panel.current?.querySelector<HTMLElement>(FOCUSABLE);
    (first ?? panel.current)?.focus();
    return () => {
      if (opener.current instanceof HTMLElement) opener.current.focus();
    };
  }, [open]);

  const onKeyDown = useCallback((event: React.KeyboardEvent) => {
    if (event.key === 'Escape' && !busy) {
      event.stopPropagation();
      onClose();
      return;
    }
    if (event.key !== 'Tab' || !panel.current) return;
    const items = Array.from(panel.current.querySelectorAll<HTMLElement>(FOCUSABLE));
    if (!items.length) return;
    const first = items[0];
    const last = items[items.length - 1];
    if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
    else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
  }, [busy, onClose]);

  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4" onKeyDown={onKeyDown}>
      <div className="gs-fade-in absolute inset-0 bg-gs-overlay" aria-hidden="true" onClick={() => { if (!busy) onClose(); }} />
      <div
        ref={panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={description ? descId : undefined}
        tabIndex={-1}
        className="gs-pop-in gs-lift-lg relative w-full max-w-md rounded-gs-dialog border-2 border-gs-outline bg-gs-surface outline-none"
      >
        <div className="flex gap-3 px-6 pt-6 pb-2">
          {icon && (
            <span className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline text-gs-text ${tone === 'destructive' ? 'bg-gs-tint-red' : 'bg-gs-tint-blue'}`}>
              <AppIcon name={icon} size={18} />
            </span>
          )}
          <div className="flex flex-1 flex-col gap-1">
            <h2 id={titleId} className="text-2xl leading-[30px] font-bold text-gs-text">{title}</h2>
            {description && <p id={descId} className="text-[15px] leading-[22px] text-gs-text">{description}</p>}
            {children}
          </div>
        </div>
        <div className="flex justify-end gap-3 px-6 pt-3 pb-6">{actions}</div>
      </div>
    </div>
  );
};

/** Convenience confirm dialog (delete, revoke, remove link). Cancel never confirms. */
export const ConfirmDialog: React.FC<{
  open: boolean;
  title: string;
  description: string;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
  destructive?: boolean;
  busy?: boolean;
  icon?: IconName;
}> = ({ open, title, description, confirmLabel, onConfirm, onCancel, destructive = false, busy = false, icon }) => (
  <Dialog
    open={open}
    title={title}
    description={description}
    onClose={onCancel}
    icon={icon ?? (destructive ? 'trash-2' : undefined)}
    tone={destructive ? 'destructive' : 'default'}
    busy={busy}
    actions={(
      <>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>Cancel</Button>
        <Button variant={destructive ? 'destructive' : 'primary'} onClick={onConfirm} loading={busy} icon={destructive ? 'trash-2' : undefined}>
          {confirmLabel}
        </Button>
      </>
    )}
  />
);

export type MenuItem = { label: string; icon?: IconName; onSelect: () => void; destructive?: boolean; disabled?: boolean; shortcut?: string };

/** Button that opens a menu. Destructive items are listed last after a divider. */
export const Menu: React.FC<{ label: string; items: MenuItem[]; trigger?: IconName; align?: 'start' | 'end' }> = ({
  label, items, trigger = 'ellipsis-vertical', align = 'end',
}) => {
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const button = useRef<HTMLButtonElement>(null);
  const list = useRef<HTMLDivElement>(null);
  const ordered = [...items.filter((i) => !i.destructive), ...items.filter((i) => i.destructive)];
  const firstDanger = ordered.findIndex((i) => i.destructive);

  useEffect(() => {
    if (!open) return undefined;
    list.current?.querySelector<HTMLElement>('[role="menuitem"]:not([aria-disabled="true"])')?.focus();
    const onDocPointer = (event: PointerEvent) => {
      if (!list.current?.contains(event.target as Node) && !button.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener('pointerdown', onDocPointer);
    return () => document.removeEventListener('pointerdown', onDocPointer);
  }, [open]);

  const close = (refocus = true) => { setOpen(false); if (refocus) button.current?.focus(); };
  const onKey = (event: React.KeyboardEvent) => {
    const nodes = Array.from(list.current?.querySelectorAll<HTMLElement>('[role="menuitem"]:not([aria-disabled="true"])') ?? []);
    const index = nodes.indexOf(document.activeElement as HTMLElement);
    if (event.key === 'Escape' || event.key === 'Tab') { if (event.key === 'Escape') event.preventDefault(); close(event.key === 'Escape'); }
    else if (event.key === 'ArrowDown') { event.preventDefault(); nodes[(index + 1) % nodes.length]?.focus(); }
    else if (event.key === 'ArrowUp') { event.preventDefault(); nodes[(index - 1 + nodes.length) % nodes.length]?.focus(); }
    else if (event.key === 'Home') { event.preventDefault(); nodes[0]?.focus(); }
    else if (event.key === 'End') { event.preventDefault(); nodes[nodes.length - 1]?.focus(); }
  };

  return (
    <div className="relative inline-block">
      <button
        ref={button}
        type="button"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-9 w-9 items-center justify-center rounded-gs-button text-gs-text hover:bg-gs-surface-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus"
      >
        <AppIcon name={trigger} size={18} />
      </button>
      {open && (
        <div
          ref={list}
          id={menuId}
          role="menu"
          aria-label={label}
          onKeyDown={onKey}
          className={`absolute z-40 mt-1 min-w-52 gs-lift rounded-gs-card border-2 border-gs-outline bg-gs-surface p-1 ${align === 'end' ? 'right-0' : 'left-0'}`}
        >
          {ordered.map((item, index) => (
            <React.Fragment key={item.label}>
              {index === firstDanger && firstDanger > 0 && <div role="separator" className="my-1 h-px bg-gs-divider" />}
              <div
                role="menuitem"
                tabIndex={-1}
                aria-disabled={item.disabled || undefined}
                onClick={() => { if (!item.disabled) { close(); item.onSelect(); } }}
                onKeyDown={(event) => {
                  if ((event.key === 'Enter' || event.key === ' ') && !item.disabled) { event.preventDefault(); close(); item.onSelect(); }
                }}
                className={[
                  'flex min-h-9 cursor-pointer items-center gap-3 rounded-[4px] px-2 text-sm outline-none',
                  item.disabled ? 'cursor-not-allowed text-gs-text-disabled' : item.destructive ? 'text-gs-error hover:bg-gs-error-bg focus:bg-gs-error-bg' : 'text-gs-text hover:bg-gs-surface-2 focus:bg-gs-surface-2',
                ].join(' ')}
              >
                {item.icon && <AppIcon name={item.icon} size={16} />}
                <span className="flex-1">{item.label}</span>
                {item.shortcut && <kbd className="font-body text-xs text-gs-text-2">{item.shortcut}</kbd>}
              </div>
            </React.Fragment>
          ))}
        </div>
      )}
    </div>
  );
};

/** Tooltip shown on hover and keyboard focus; the trigger is described by it. */
export const Tooltip: React.FC<{ text: string; children: React.ReactElement }> = ({ text, children }) => {
  const [open, setOpen] = useState(false);
  const id = useId();
  const child = React.Children.only(children) as React.ReactElement<Record<string, unknown>>;
  return (
    <span
      className="relative inline-flex"
      onMouseEnter={() => setOpen(true)}
      onMouseLeave={() => setOpen(false)}
      onFocus={() => setOpen(true)}
      onBlur={() => setOpen(false)}
      onKeyDown={(event) => { if (event.key === 'Escape') setOpen(false); }}
    >
      {React.cloneElement(child, { 'aria-describedby': id })}
      <span
        id={id}
        role="tooltip"
        className={`pointer-events-none absolute bottom-full left-0 z-40 mb-2 max-w-xs rounded-[4px] bg-gs-text px-2 py-1 text-xs text-gs-bg shadow-gs-float ${open ? 'visible opacity-100' : 'invisible opacity-0'}`}
      >
        {text}
      </span>
    </span>
  );
};

/** Shared look for inputs and selects drawn outside TextField. */
export const fieldClass = 'h-11 w-full rounded-gs-input border-2 border-gs-outline bg-gs-surface px-3 font-body text-sm text-gs-text placeholder:text-gs-text-3 '
  + 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus disabled:border-dashed disabled:border-gs-border-strong disabled:bg-gs-surface-3 disabled:text-gs-text-disabled';

/** Frame for the console's form dialogs: outlined card on a hard shadow, a bold title and a close button. */
export const ModalFrame: React.FC<{
  title: string;
  titleId: string;
  closeLabel: string;
  onClose: () => void;
  icon: IconName;
  tint?: string;
  busy?: boolean;
  describedBy?: string;
  size?: 'md' | 'lg' | 'xl';
  children: React.ReactNode;
}> = ({ title, titleId, closeLabel, onClose, icon, tint = 'bg-gs-tint-blue', busy = false, describedBy, size = 'lg', children }) => (
  <div className="gs-fade-in fixed inset-0 z-50 flex justify-center overflow-y-auto bg-gs-overlay p-4 sm:p-6">
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby={titleId}
      aria-describedby={describedBy}
      aria-busy={busy}
      className={`gs-pop-in gs-lift-lg relative my-auto flex w-full flex-col rounded-gs-dialog border-2 border-gs-outline bg-gs-surface ${size === 'md' ? 'max-w-lg' : size === 'xl' ? 'max-w-2xl' : 'max-w-xl'}`}
    >
      <div className="flex items-start gap-3 px-6 pt-6">
        <span aria-hidden="true" className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline text-gs-text ${tint}`}>
          <AppIcon name={icon} size={20} />
        </span>
        <h2 id={titleId} className="min-w-0 flex-1 pt-1 text-2xl leading-[30px] font-bold text-gs-text">{title}</h2>
        <IconButton icon="x" label={closeLabel} onClick={onClose} disabled={busy} className="-mr-2" />
      </div>
      {children}
    </div>
  </div>
);

/** A problem inside a dialog. */
export const ModalError: React.FC<{ id?: string; children: React.ReactNode }> = ({ id, children }) => (
  <div id={id} role="alert" className="flex gap-2 rounded-gs-input border-2 border-gs-error bg-gs-error-bg p-3 text-sm font-medium text-gs-error">
    <AppIcon name="circle-alert" size={16} className="mt-0.5 shrink-0" />
    <span>{children}</span>
  </div>
);
