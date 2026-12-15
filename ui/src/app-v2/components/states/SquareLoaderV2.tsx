/*
 * From Uiverse.io by ZacharyCrespin - https://uiverse.io/ZacharyCrespin/grumpy-stingray-26
 * MIT License, Copyright (c) ZacharyCrespin (Zachary Crespin)
 *
 * Styles: .gs-square-loader in styles/v2-theme.css. Decorative; the screen around it carries the status text.
 */
import React from 'react';

const SQUARES = [1, 2, 3, 4, 5, 6, 7];

export const SquareLoaderV2: React.FC<{ className?: string }> = ({ className = '' }) => (
  <div className={`gs-square-loader ${className}`.trim()} aria-hidden="true" data-testid="square-loader">
    {SQUARES.map((n) => <div key={n} className="gs-square-loader__square" />)}
  </div>
);
