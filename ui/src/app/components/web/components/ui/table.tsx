import React from 'react';
import { Check, Minus } from 'lucide-react';

export interface Column<T> {
  accessorKey: keyof T;
  header: string;
}

export interface DataTableProps<T> {
  columns: Column<T>[];
  data: T[];
  selectedRows?: Set<any>;
  onRowSelect?: (row: T, selected: boolean) => void;
  onSelectAll?: (selected: boolean) => void;
}

export function DataTable<T extends { id: any; name?: string }>({
  columns,
  data = [],
  selectedRows = new Set(),
  onRowSelect,
  onSelectAll,
}: DataTableProps<T>) {
  const isAllSelected = data.length > 0 && selectedRows.size === data.length;
  const isPartiallySelected = data.length > 0 && selectedRows.size > 0 && selectedRows.size < data.length;

  const selectAllState = data.length === 0 ? 'unchecked' : isAllSelected ? 'checked' : isPartiallySelected ? 'indeterminate' : 'unchecked';

  const handleSelectAllClick = () => {
    if (onSelectAll) {
      onSelectAll(!isAllSelected);
    }
  };

  return (
    <div
      style={{
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        border: '1.5px solid var(--esc-border, #E5E1D8)',
        borderRadius: 'var(--radius-md, 16px)',
        overflow: 'hidden',
        width: '100%',
      }}
    >
      <table style={{ width: '100%', borderCollapse: 'collapse', textAlign: 'left' }}>
        <thead>
          <tr style={{ backgroundColor: 'var(--esc-canvas, #F5F4EF)', borderBottom: '1.5px solid var(--esc-border, #E5E1D8)' }}>
            <th style={{ width: '44px', padding: '12px 16px' }}>
              <button
                type="button"
                role="checkbox"
                aria-label="Select all"
                aria-checked={selectAllState === 'indeterminate' ? 'mixed' : isAllSelected}
                data-state={selectAllState}
                onClick={handleSelectAllClick}
                style={{
                  width: '20px',
                  height: '20px',
                  borderRadius: '4px',
                  border: selectAllState !== 'unchecked' ? '2px solid var(--esc-midnight, #254B73)' : '1.5px solid var(--esc-border, #E5E1D8)',
                  backgroundColor: selectAllState !== 'unchecked' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
                  color: '#FFFFFF',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  padding: 0,
                }}
              >
                {selectAllState === 'checked' && <Check size={14} />}
                {selectAllState === 'indeterminate' && <Minus size={14} />}
              </button>
            </th>
            {columns.map((col) => (
              <th
                key={String(col.accessorKey)}
                style={{
                  padding: '12px 16px',
                  fontSize: '13px',
                  fontWeight: 700,
                  color: 'var(--esc-ink-muted, #6B7280)',
                  fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                }}
              >
                {col.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {data.length === 0 ? (
            <tr>
              <td colSpan={columns.length + 1} style={{ padding: '32px', textAlign: 'center', color: 'var(--esc-ink-muted, #6B7280)' }}>
                No rows to display
              </td>
            </tr>
          ) : (
            data.map((row) => {
              const isSelected = selectedRows.has(row.id);
              const label = row.name || row.id;

              return (
                <tr
                  key={row.id}
                  style={{
                    borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
                    backgroundColor: isSelected ? 'var(--esc-ice-blue, #D9EAF7)' : '#FFFFFF',
                  }}
                >
                  <td style={{ padding: '12px 16px' }}>
                    <button
                      type="button"
                      role="checkbox"
                      aria-label={`Select row ${label}`}
                      aria-checked={isSelected}
                      data-state={isSelected ? 'checked' : 'unchecked'}
                      onClick={() => onRowSelect?.(row, !isSelected)}
                      style={{
                        width: '20px',
                        height: '20px',
                        borderRadius: '4px',
                        border: isSelected ? '2px solid var(--esc-midnight, #254B73)' : '1.5px solid var(--esc-border, #E5E1D8)',
                        backgroundColor: isSelected ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
                        color: '#FFFFFF',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        cursor: 'pointer',
                        padding: 0,
                      }}
                    >
                      {isSelected && <Check size={14} />}
                    </button>
                  </td>
                  {columns.map((col) => (
                    <td
                      key={String(col.accessorKey)}
                      style={{
                        padding: '12px 16px',
                        fontSize: '14px',
                        color: 'var(--esc-ink, #202A35)',
                      }}
                    >
                      {String(row[col.accessorKey] ?? '')}
                    </td>
                  ))}
                </tr>
              );
            })
          )}
        </tbody>
      </table>
    </div>
  );
}
