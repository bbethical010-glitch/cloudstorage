/**
 * Graphite Signal overlays (G1): modal dialog, context menu and tooltip. Keyboard behaviour follows the WAI-ARIA
 * patterns: dialogs trap focus, close on Escape and return focus; menus use arrow keys; tooltips show on hover
 * and focus. Floating surfaces are the only places with a shadow.
 */
import React, { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { AppIcon, type IconName } from './AppIcon';
import { Button } from './controls';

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
        className="gs-pop-in relative w-full max-w-md rounded-gs-dialog border border-gs-border bg-gs-surface-raised shadow-gs-float outline-none"
      >
        <div className="flex gap-3 px-5 pt-5 pb-4">
          {icon && (
            <span className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full ${tone === 'destructive' ? 'bg-gs-error-bg text-gs-error' : 'bg-gs-surface-2 text-gs-text'}`}>
              <AppIcon name={icon} size={18} />
            </span>
          )}
          <div className="flex flex-1 flex-col gap-1">
            <h2 id={titleId} className="text-base font-semibold text-gs-text">{title}</h2>
            {description && <p id={descId} className="text-sm text-gs-text-2">{description}</p>}
            {children}
          </div>
        </div>
        <div className="flex justify-end gap-2 rounded-b-gs-dialog border-t border-gs-divider bg-gs-surface-2 px-5 py-3">{actions}</div>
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
        className="inline-flex h-9 w-9 items-center justify-center rounded-gs-button text-gs-text-2 hover:bg-gs-surface-2 hover:text-gs-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus"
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
          className={`absolute z-40 mt-1 min-w-52 rounded-gs-card border border-gs-border bg-gs-surface-raised p-1 shadow-gs-float ${align === 'end' ? 'right-0' : 'left-0'}`}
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
                {item.shortcut && <kbd className="font-mono text-xs text-gs-text-2">{item.shortcut}</kbd>}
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
