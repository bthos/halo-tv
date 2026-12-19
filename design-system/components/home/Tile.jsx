import React from 'react';
import { Icon } from '../core/Icon.jsx';

export function Tile({ icon, label, status, state = 'off', focused, onSelect }) {
  return (
    <div
      className="ds-tile ds-focusable"
      tabIndex={0}
      role="button"
      data-state={state}
      data-focused={focused ? 'true' : undefined}
      onClick={onSelect}
    >
      <div className="ds-tile__label">
        {icon ? <Icon name={icon} size={32} /> : null}
        <span>{label}</span>
      </div>
      {status ? <div className="ds-tile__status">{status}</div> : null}
    </div>
  );
}
