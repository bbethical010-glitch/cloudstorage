import React from 'react';
import { useThemeMode, type ThemeMode } from '../../lib/theme';
import { Card, Segmented } from '../ui';

/** Light / dark / system choice for this browser. Saved locally; it does not change the phone app. */
export const AppearanceSettingV2: React.FC = () => {
  const { mode, setMode } = useThemeMode();
  return (
    <Card className="flex flex-col gap-3" aria-labelledby="appearance-title" role="group">
      <div className="flex flex-col gap-1">
        <h3 id="appearance-title" className="text-base font-semibold text-gs-text">Appearance</h3>
        <p className="text-sm text-gs-text-2">Use this device's setting, or always light or dark. Saved in this browser.</p>
      </div>
      <Segmented<ThemeMode>
        label="Appearance"
        value={mode}
        onChange={setMode}
        options={[
          { value: 'system', label: 'System', icon: 'monitor' },
          { value: 'light', label: 'Light', icon: 'sun' },
          { value: 'dark', label: 'Dark', icon: 'moon' },
        ]}
      />
    </Card>
  );
};
