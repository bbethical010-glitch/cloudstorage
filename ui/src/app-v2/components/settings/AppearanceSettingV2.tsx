import React from 'react';
import { useThemeMode, type ThemeMode } from '../../lib/theme';

const OPTIONS: ReadonlyArray<{ mode: ThemeMode; label: string }> = [
  { mode: 'system', label: 'System' },
  { mode: 'light', label: 'Light' },
  { mode: 'dark', label: 'Dark' },
];

/** Light / dark / system choice for this browser. Saved locally; it does not change the phone app. */
export const AppearanceSettingV2: React.FC = () => {
  const { mode, setMode } = useThemeMode();
  return (
    <section
      aria-labelledby="appearance-title"
      className="bg-gs-surface border border-gs-border rounded-gs-card p-6 flex flex-col gap-3"
    >
      <div className="flex flex-col gap-1">
        <h3 id="appearance-title" className="font-semibold text-base text-gs-text">Appearance</h3>
        <p className="text-sm text-gs-text-2">Use this device's setting, or always light or dark. Saved in this browser.</p>
      </div>
      <div role="radiogroup" aria-labelledby="appearance-title" className="grid grid-cols-3 gap-2">
        {OPTIONS.map(({ mode: option, label }) => {
          const selected = option === mode;
          return (
            <button
              key={option}
              type="button"
              role="radio"
              aria-checked={selected}
              data-testid={`appearance-${option}`}
              onClick={() => setMode(option)}
              className={`min-h-11 rounded-gs-button px-3 text-sm font-semibold transition-colors ${
                selected
                  ? 'bg-gs-primary-subtle text-gs-primary-text border-2 border-gs-primary'
                  : 'bg-gs-surface text-gs-text border border-gs-control-border hover:bg-gs-surface-2'
              }`}
            >
              {label}
            </button>
          );
        })}
      </div>
    </section>
  );
};
