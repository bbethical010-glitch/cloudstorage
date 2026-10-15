import React, { useState, useEffect } from 'react';

interface ContextMenuProps {
  anchorEl: React.RefObject<HTMLElement | null>;
  file: { id: string; name: string; isDirectory: boolean };
  onAction: (action: string) => void;
}

export const ContextMenu: React.FC<ContextMenuProps> = ({
  anchorEl,
  file,
  onAction,
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [position, setPosition] = useState({ x: 0, y: 0 });

  useEffect(() => {
    const el = anchorEl.current;
    if (!el) return;

    const handleContextMenu = (e: MouseEvent) => {
      e.preventDefault();
      setPosition({ x: e.clientX, y: e.clientY });
      setIsOpen(true);
    };

    el.addEventListener('contextmenu', handleContextMenu);
    return () => {
      el.removeEventListener('contextmenu', handleContextMenu);
    };
  }, [anchorEl]);

  useEffect(() => {
    const handleClickOutside = () => setIsOpen(false);
    if (isOpen) {
      window.addEventListener('click', handleClickOutside);
    }
    return () => window.removeEventListener('click', handleClickOutside);
  }, [isOpen]);

  if (!isOpen) return null;

  return (
    <div
      role="menu"
      style={{
        position: 'fixed',
        top: position.y,
        left: position.x,
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        border: '1.5px solid var(--esc-border, #E5E1D8)',
        borderRadius: 'var(--radius-sm, 8px)',
        boxShadow: 'var(--shadow-md)',
        padding: '4px',
        zIndex: 9999,
        minWidth: '140px',
        display: 'flex',
        flexDirection: 'column',
      }}
    >
      <button
        type="button"
        role="menuitem"
        onClick={() => {
          onAction('open');
          setIsOpen(false);
        }}
        style={{
          padding: '8px 12px',
          background: 'none',
          border: 'none',
          textAlign: 'left',
          fontSize: '14px',
          fontWeight: 600,
          color: 'var(--esc-ink, #202A35)',
          cursor: 'pointer',
          borderRadius: '4px',
        }}
      >
        Open
      </button>
      <button
        type="button"
        role="menuitem"
        onClick={() => {
          onAction('download');
          setIsOpen(false);
        }}
        style={{
          padding: '8px 12px',
          background: 'none',
          border: 'none',
          textAlign: 'left',
          fontSize: '14px',
          fontWeight: 600,
          color: 'var(--esc-ink, #202A35)',
          cursor: 'pointer',
          borderRadius: '4px',
        }}
      >
        Download
      </button>
      <button
        type="button"
        role="menuitem"
        onClick={() => {
          onAction('delete');
          setIsOpen(false);
        }}
        style={{
          padding: '8px 12px',
          background: 'none',
          border: 'none',
          textAlign: 'left',
          fontSize: '14px',
          fontWeight: 600,
          color: 'var(--esc-alert-red, #E63946)',
          cursor: 'pointer',
          borderRadius: '4px',
        }}
      >
        Delete
      </button>
    </div>
  );
};
