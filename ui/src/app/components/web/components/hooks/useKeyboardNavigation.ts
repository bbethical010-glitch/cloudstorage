import { useCallback, useEffect, useRef } from 'react';

interface KeyboardNavigationOptions {
  onEnter?: (itemId: string) => void;
  onDelete?: (itemId: string) => void;
  onArrowUp?: (currentIndex: number) => number;
  onArrowDown?: (currentIndex: number) => number;
  onArrowLeft?: () => void;
  onArrowRight?: () => void;
  onA?: (selectedIds: string[]) => void; // Select all
  onEscape?: () => void;
  onCopy?: (selectedIds: string[]) => void;
  onPaste?: () => void;
  onSelect?: (itemId: string, shiftKey: boolean) => void;
}

export const useKeyboardNavigation = ({
  onEnter,
  onDelete,
  onArrowUp,
  onArrowDown,
  onArrowLeft,
  onArrowRight,
  onA,
  onEscape,
  onCopy,
  onPaste,
  onSelect
}: KeyboardNavigationOptions = {}) => {
  const targetElement = useRef<HTMLElement | null>(null);
  const lastSelectedIndex = useRef<number | null>(null);

  const handleKeyDown = useCallback((e: KeyboardEvent) => {
    // Ignore if input/textarea is focused
    const target = e.target as HTMLElement;
    if (
      target.tagName === 'INPUT' ||
      target.tagName === 'TEXTAREA' ||
      target.isContentEditable
    ) {
      return;
    }

    switch (e.key) {
      case 'Enter':
        if (onEnter) {
          e.preventDefault();
          // In a real implementation, we'd get the currently focused item
          // For now, we'll pass a placeholder - this would be implemented
          // based on your specific UI state
          onEnter('focused-item-id');
        }
        break;

      case 'Delete':
      case 'Backspace':
        if (onDelete) {
          e.preventDefault();
          onDelete('selected-item-id');
        }
        break;

      case 'ArrowUp':
        if (onArrowUp) {
          e.preventDefault();
          const newIndex = onArrowUp(lastSelectedIndex.current ?? 0);
          lastSelectedIndex.current = newIndex;
        }
        break;

      case 'ArrowDown':
        if (onArrowDown) {
          e.preventDefault();
          const newIndex = onArrowDown(lastSelectedIndex.current ?? 0);
          lastSelectedIndex.current = newIndex;
        }
        break;

      case 'ArrowLeft':
        if (onArrowLeft) {
          e.preventDefault();
          onArrowLeft();
        }
        break;

      case 'ArrowRight':
        if (onArrowRight) {
          e.preventDefault();
          onArrowRight();
        }
        break;

      case 'a':
        if (e.ctrlKey || e.metaKey) {
          e.preventDefault();
          if (onA) {
            // Would pass all selected IDs in a real implementation
            onA([]);
          }
        }
        break;

      case 'c':
        if (e.ctrlKey || e.metaKey) {
          e.preventDefault();
          if (onCopy) {
            // Would pass selected IDs in a real implementation
            onCopy([]);
          }
        }
        break;

      case 'v':
        if (e.ctrlKey || e.metaKey) {
          e.preventDefault();
          if (onPaste) {
            onPaste();
          }
        }
        break;

      case 'Escape':
        if (onEscape) {
          e.preventDefault();
          onEscape();
        }
        break;

      case ' ':
        if (onSelect) {
          e.preventDefault();
          // Space key for selection (without modifying existing selection)
          onSelect('space-selected-item', false);
        }
        break;

      default:
        break;
    }
  }, [
    onEnter,
    onDelete,
    onArrowUp,
    onArrowDown,
    onArrowLeft,
    onArrowRight,
    onA,
    onEscape,
    onCopy,
    onPaste,
    onSelect
  ]);

  useEffect(() => {
    const element = targetElement.current;
    if (!element) return;

    element.addEventListener('keydown', handleKeyDown);

    return () => {
      element.removeEventListener('keydown', handleKeyDown);
    };
  }, [handleKeyDown, targetElement]);

  // Set the target element for keyboard events
  const setTargetElement = useCallback((element: HTMLElement | null) => {
    targetElement.current = element;
  }, []);

  return {
    setTargetElement
  };
};