import * as React from 'react';
import { Copy, Trash2, Edit, Folder, Share2 } from 'lucide-react';
import * as ContextMenuPrimitive from '@radix-ui/react-context-menu';

interface FileActionItem {
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  onSelect: () => void;
  disabled?: boolean;
  isSelected?: boolean;
  hasShortcut?: string;
}

interface ContextMenuProps {
  anchorEl: React.RefObject<HTMLElement | null> | null;
  file: {
    id: string;
    name: string;
    isDirectory: boolean;
  };
  onAction: (action: string) => void;
}

export const ContextMenu = ({
  anchorEl,
  file,
  onAction,
}: ContextMenuProps) => {
  const triggerRef = React.useRef<HTMLSpanElement>(null);

  React.useEffect(() => {
    const anchor = anchorEl?.current;
    const trigger = triggerRef.current;
    if (!anchor || !trigger) return;

    const handleContextMenu = (event: MouseEvent) => {
      event.preventDefault();
      trigger.dispatchEvent(new MouseEvent('contextmenu', {
        bubbles: true,
        cancelable: true,
        clientX: event.clientX,
        clientY: event.clientY,
        button: 2,
      }));
    };
    anchor.addEventListener('contextmenu', handleContextMenu);
    return () => anchor.removeEventListener('contextmenu', handleContextMenu);
  }, [anchorEl]);

  const actions: FileActionItem[] = [
    {
      label: 'Open',
      icon: file.isDirectory ? Folder : Edit,
      onSelect: () => onAction('open'),
      hasShortcut: 'Enter',
    },
    {
      label: 'Download',
      icon: file.isDirectory ? Folder : Download,
      onSelect: () => onAction('download'),
    },
    {
      label: 'Rename',
      icon: Edit,
      onSelect: () => onAction('rename'),
    },
    {
      label: 'Move',
      icon: Folder,
      onSelect: () => onAction('move'),
    },
    {
      label: 'Duplicate',
      icon: Copy,
      onSelect: () => onAction('duplicate'),
    },
    {
      label: 'Share',
      icon: Share2,
      onSelect: () => onAction('share'),
    },
    {
      label: 'Delete',
      icon: Trash2,
      onSelect: () => onAction('delete'),
      isSelected: false,
    },
  ];

  return (
    <ContextMenuPrimitive.Root>
      <ContextMenuPrimitive.Trigger asChild>
        <span
          ref={triggerRef}
          aria-hidden="true"
          className="fixed left-0 top-0 h-px w-px opacity-0"
        />
      </ContextMenuPrimitive.Trigger>
      <ContextMenuPrimitive.Portal>
      <ContextMenuPrimitive.Content className="w-56 rounded-md border bg-popover p-1 shadow-md">
        <ContextMenuPrimitive.Label className="px-2 py-1.5 text-sm font-medium text-muted-foreground">
          {file.name}
        </ContextMenuPrimitive.Label>
        <ContextMenuPrimitive.Separator className="my-1 h-px bg-border" />
        {actions.map((action, index) => (
          <ContextMenuPrimitive.Item
            key={index}
            onSelect={action.onSelect}
            disabled={action.disabled}
            className="flex items-center space-x-3 rounded-sm px-2 py-1.5 text-sm hover:bg-muted/50"
          >
            {action.icon && <action.icon className="h-4 w-4 shrink-0" />}
            <span className="flex-1">{action.label}</span>
            {action.hasShortcut && (
              <span className="ml-2 flex items-center justify-center w-8 h-8 text-xs text-muted-foreground">
                {action.hasShortcut}
              </span>
            )}
          </ContextMenuPrimitive.Item>
        ))}
        <ContextMenuPrimitive.Separator className="my-1 h-px bg-border" />
        <ContextMenuPrimitive.Item
          onSelect={() => onAction('delete')}
          className="flex items-center space-x-3 rounded-sm px-2 py-1.5 text-sm text-destructive hover:bg-destructive/10"
        >
          <Trash2 className="h-4 w-4 shrink-0 text-destructive" />
          <span className="flex-1">Delete</span>
        </ContextMenuPrimitive.Item>
      </ContextMenuPrimitive.Content>
      </ContextMenuPrimitive.Portal>
    </ContextMenuPrimitive.Root>
  );
};

// Simple icon fallbacks if lucide icons aren't available
const Download = ({ className }: { className?: string }) => (
  <svg xmlns="http://www.w3.org/2000/svg" className={className ?? 'h-4 w-4'} fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1M5 10l5 5 5-5" />
  </svg>
);

ContextMenu.displayName = 'ContextMenu';
