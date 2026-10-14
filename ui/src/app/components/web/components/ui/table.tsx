import * as React from 'react';
import { Checkbox } from './checkbox';
import { cn } from '../../../ui/utils';

type DataTableKey<T> = T[keyof T];

interface DataTableProps<T> {
  columns: {
    accessorKey: keyof T;
    header: string;
    className?: string;
  }[];
  data: T[];
  selectedRows: Set<DataTableKey<T>>;
  onRowSelect: (row: T, selected: boolean) => void;
  onSelectAll: (selected: boolean) => void;
  className?: string;
}

interface DataTableHeaderProps {
  className?: string;
}

interface DataTableBodyProps<T> {
  columns: {
    accessorKey: keyof T;
    header: string;
    className?: string;
  }[];
  data: T[];
  selectedRows: Set<DataTableKey<T>>;
  onRowSelect: (row: T, selected: boolean) => void;
}

interface DataTableFooterProps {
  className?: string;
}

export const DataTable = <T,>({
  columns,
  data,
  selectedRows,
  onRowSelect,
  onSelectAll,
  className = '',
}: DataTableProps<T>) => {
  const rowKey = (row: T): DataTableKey<T> => row[columns[0].accessorKey];
  const selectedCount = data.reduce((count, row) => count + (selectedRows.has(rowKey(row)) ? 1 : 0), 0);
  const isAllSelected = data.length > 0 && selectedCount === data.length;
  const isPartiallySelected = selectedCount > 0 && !isAllSelected;

  return (
    <div className={cn('w-full overflow-hidden rounded-border border border-divider', className)}>
      <div className="overflow-x-auto">
        <table className="min-w-full divide-y divide-divider">
          <thead className="bg-background/50">
            <tr>
              {columns.map((column, index) => (
                <th
                  key={index}
                  className={cn(
                    'px-6 py-3 text-left text-xs font-medium text-muted-foreground uppercase tracking-wider',
                    column.className
                  )}
                >
                  <div className="flex items-center space-x-2">
                    {index === 0 && (
                      <Checkbox
                        checked={isPartiallySelected ? 'indeterminate' : isAllSelected}
                        onCheckedChange={(checked) => onSelectAll(checked === true)}
                        aria-label="Select all"
                      />
                    )}
                    {index > 0 && column.header}
                  </div>
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-divider">
            {data.map((row, index) => (
              <tr key={index} className="hover:bg-muted/50">
                {columns.map((column, colIndex) => (
                  <td
                    key={colIndex}
                    className={cn(
                      'px-6 py-4 text-sm text-foreground whitespace-nowrap',
                      column.className
                    )}
                  >
                    {colIndex === 0 && (
                      <Checkbox
                        checked={selectedRows.has(rowKey(row))}
                        onCheckedChange={(checked) => onRowSelect(row, checked === true)}
                        aria-label={`Select row ${index + 1}`}
                      />
                    )}
                    {colIndex > 0 && String(row[column.accessorKey])}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

DataTable.displayName = 'DataTable';
