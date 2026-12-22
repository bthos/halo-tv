import React from 'react';
import { Icon } from '../core/Icon.jsx';

export function StatusStrip({ brand = 'Halo TV', time, chips = [] }) {
  return (
    <div className="ds-strip">
      <div className="ds-strip__brand ds-wordmark">{brand}</div>
      <div className="ds-strip__chips">
        {chips.map((c, i) => (
          <span className="ds-chip" data-tone={c.tone} key={i}>
            {c.icon ? <Icon name={c.icon} size={24} /> : null}
            {c.label}
          </span>
        ))}
      </div>
      <div className="ds-strip__clock">{time}</div>
    </div>
  );
}
