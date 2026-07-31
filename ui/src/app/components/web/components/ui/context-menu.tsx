import * as React from 'react';
import { Check, Copy, Trash2, Edit, Folder, Share2 } from 'lucide-react';
import { Menu, MenuTrigger, MenuItem, MenuCheckboxItem, MenuContent, MenuItemIndicator, MenuSeparator, MenuRadioGroup, MenuRadioItem, MenuLabel, Command, CommandList, CommandEmpty, CommandGroup, CommandItem, CommandShortcut, Separator } from '@/components/ui/menu';

interface FileActionItem {
  label: string;
  icon: React.ComponentType<any>;
  onSelect: () => void;
  disabled?: boolean;
  isSelected?: boolean;
  hasShortcut?: string;
}

interface ContextMenuProps {
  anchorEl: React.RefObject<HTMLElement> | null;
  file: {
    id: string;
    name: string;
    isDirectory: boolean;
    [key: string]: any;
  };
  onAction: (action: string) => void;
}

export const ContextMenu = ({
  anchorEl,
  file,
  onAction,
}: ContextMenuProps) => {
  if (!anchorEl?.current) return null;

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
      disabled: true, // Placeholder - would check permissions
    },
    {
      label: 'Delete',
      icon: Trash2,
      onSelect: () => onAction('delete'),
      isSelected: false,
    },
  ];

  return (
    <Menu>
      <MenuTrigger asChild>
        <div ref={ref => { if (ref) anchorEl.current = ref; }} />
      </MenuTrigger>
      <MenuContent className="w-56 p-1">
        <MenuLabel className="px-2 py-1.5 text-sm font-medium text-muted-foreground">
          {file.name}
        </MenuLabel>
        <MenuSeparator className="my-1" />
        {actions.map((action, index) => (
          <MenuItem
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
            <MenuItemIndicator />
          </MenuItem>
        ))}
        <MenuSeparator className="my-1" />
        <MenuItem
          onSelect={() => onAction('delete')}
          className="flex items-center space-x-3 rounded-sm px-2 py-1.5 text-sm text-destructive hover:bg-destructive/10"
        >
          <Trash2 className="h-4 w-4 shrink-0 text-destructive" />
          <span className="flex-1">Delete</span>
          <MenuItemIndicator />
        </MenuItem>
      </MenuContent>
    </Menu>
  );
};

// Simple icon fallbacks if lucide icons aren't available
const Download = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1M5 10l5 5 5-5" />
  </svg>
);

ContextMenu.displayName = 'ContextMenu';