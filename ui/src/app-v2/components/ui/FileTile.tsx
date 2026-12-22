import React from 'react';
import { AppIcon } from './AppIcon';
import { fileLook } from '../../lib/fileType';

/** A small outlined square with the file's kind: tint plus icon. Decorative; the name next to it carries the meaning. */
export const FileTile: React.FC<{ name: string; isDirectory?: boolean; size?: 'sm' | 'md' | 'lg'; className?: string }> = ({
  name, isDirectory = false, size = 'md', className = '',
}) => {
  const look = fileLook(name, isDirectory);
  const box = size === 'sm' ? 'h-8 w-8' : size === 'lg' ? 'h-12 w-12' : 'h-10 w-10';
  return (
    <span aria-hidden="true" className={`flex shrink-0 items-center justify-center rounded-[5px] border-2 border-gs-outline text-gs-text ${box} ${look.tint} ${className}`}>
      <AppIcon name={look.icon} size={size === 'sm' ? 16 : size === 'lg' ? 24 : 20} />
    </span>
  );
};

/** The square tick on a file card or row. Mustard means "chosen", like the rest of the console. */
export const SelectBox: React.FC<{ selected: boolean; name: string; onToggle: () => void; className?: string }> = ({ selected, name, onToggle, className = '' }) => (
  <button
    type="button"
    role="checkbox"
    aria-checked={selected}
    aria-label={`Select ${name}`}
    onClick={(event) => { event.stopPropagation(); onToggle(); }}
    className={`flex h-[22px] w-[22px] shrink-0 items-center justify-center rounded-[4px] border-2 border-gs-outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus ${
      selected ? 'bg-gs-secondary text-gs-on-secondary' : 'bg-gs-surface hover:bg-gs-tint-mustard'} ${className}`}
  >
    {selected && <AppIcon name="check" size={14} strokeWidth={3.5} />}
  </button>
);
