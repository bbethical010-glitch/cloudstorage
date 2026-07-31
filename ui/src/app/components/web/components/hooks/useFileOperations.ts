import { useCallback, useState } from 'react';
import { toast } from '@/components/ui/use-toast';
import { FILE_ACTIONS } from '../utils/constants';

interface FileOperationOptions {
  onRename?: (fileId: string, newName: string) => Promise<void>;
  onDelete?: (fileId: string) => Promise<void>;
  onMove?: (fileId: string, destinationId: string) => Promise<void>;
  onDuplicate?: (fileId: string) => Promise<void>;
  onShare?: (fileId: string) => Promise<string>;
}

export const useFileOperations = ({
  onRename,
  onDelete,
  onMove,
  onDuplicate,
  onShare
}: FileOperationOptions = {}) => {
  const [pendingActions, setPendingActions] = useState<Map<string, string>>(new Map());

  const isPending = useCallback((fileId: string): boolean => {
    return pendingActions.has(fileId);
  }, [pendingActions]);

  const handleRename = useCallback(async (
    fileId: string,
    newName: string
  ) => {
    if (!onRename) {
      toast({
        title: 'Action not available',
        description: 'Rename functionality is not implemented',
        variant: 'destructive'
      });
      return;
    }

    if (isPending(fileId)) return;

    try {
      setPendingActions(prev => new Map(prev.set(fileId, FILE_ACTIONS.RENAME)));
      await onRename(fileId, newName);
      toast({
        title: 'File renamed',
        description: `Successfully renamed to ${newName}`
      });
    } catch (error: any) {
      toast({
        title: 'Rename failed',
        description: error.message || 'Failed to rename file',
        variant: 'destructive'
      });
    } finally {
      setPendingActions(prev => {
        const next = new Map(prev);
        next.delete(fileId);
        return next;
      });
    }
  }, [onRename, isPending, toast]);

  const handleDelete = useCallback(async (fileId: string) => {
    if (!onDelete) {
      toast({
        title: 'Action not available',
        description: 'Delete functionality is not implemented',
        variant: 'destructive'
      });
      return;
    }

    if (isPending(fileId)) return;

    try {
      setPendingActions(prev => new Map(prev.set(fileId, FILE_ACTIONS.DELETE)));
      await onDelete(fileId);
      toast({
        title: 'File deleted',
        description: 'File has been moved to trash'
      });
    } catch (error: any) {
      toast({
        title: 'Delete failed',
        description: error.message || 'Failed to delete file',
        variant: 'destructive'
      });
    } finally {
      setPendingActions(prev => {
        const next = new Map(prev);
        next.delete(fileId);
        return next;
      });
    }
  }, [onDelete, isPending, toast]);

  const handleMove = useCallback(async (
    fileId: string,
    destinationId: string
  ) => {
    if (!onMove) {
      toast({
        title: 'Action not available',
        description: 'Move functionality is not implemented',
        variant: 'destructive'
      });
      return;
    }

    if (isPending(fileId)) return;

    try {
      setPendingActions(prev => new Map(prev.set(fileId, `${FILE_ACTIONS.MOVE}-${destinationId}`)));
      await onMove(fileId, destinationId);
      toast({
        title: 'File moved',
        description: 'File has been moved to the selected location'
      });
    } catch (error: any) {
      toast({
        title: 'Move failed',
        description: error.message || 'Failed to move file',
        variant: 'destructive'
      );
    } finally {
      setPendingActions(prev => {
        const next = new Map(prev);
        next.delete(fileId);
        return next;
      });
    }
  }, [onMove, isPending, toast]);

  const handleDuplicate = useCallback(async (fileId: string) => {
    if (!onDuplicate) {
      toast({
        title: 'Action not available',
        description: 'Duplicate functionality is not implemented',
        variant: 'destructive'
      });
      return;
    }

    if (isPending(fileId)) return;

    try {
      setPendingActions(prev => new Map(prev.set(fileId, FILE_ACTIONS.DUPLICATE)));
      await onDuplicate(fileId);
      toast({
        title: 'File duplicated',
        description: 'A copy of the file has been created'
      });
    } catch (error: any) {
      toast({
        title: 'Duplicate failed',
        description: error.message || 'Failed to duplicate file',
        variant: 'destructive'
      );
    } finally {
      setPendingActions(prev => {
        const next = new Map(prev);
        next.delete(fileId);
        return next;
      });
    }
  }, [onDuplicate, isPending, toast]);

  const handleShare = useCallback(async (fileId: string) => {
    if (!onShare) {
      toast({
        title: 'Action not available',
        description: 'Share functionality is not implemented',
        variant: 'destructive'
      });
      return;
    }

    if (isPending(fileId)) return;

    try {
      setPendingActions(prev => new Map(prev.set(fileId, FILE_ACTIONS.SHARE)));
      const shareUrl = await onShare(fileId);
      // In a real app, this would open a share dialog
      // For now, we'll just show a toast with the link
      navigator.clipboard.writeText(shareUrl).then(() => {
        toast({
          title: 'Link copied',
          description: 'Share link has been copied to clipboard'
        });
      });
    } catch (error: any) {
      toast({
        title: 'Share failed',
        description: error.message || 'Failed to generate share link',
        variant: 'destructive'
      });
    } finally {
      setPendingActions(prev => {
        const next = new Map(prev);
        next.delete(fileId);
        return next;
      });
    }
  }, [onShare, isPending, toast]);

  return {
    handleRename,
    handleDelete,
    handleMove,
    handleDuplicate,
    handleShare,
    isPending
  };
};