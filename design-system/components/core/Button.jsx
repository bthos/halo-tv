import React from 'react';
import { Icon } from './Icon.jsx';

export function Button({ variant = 'secondary', icon, disabled, focused, onClick, children }) {
  return (
    <button
      type="button"
      className="ds-button ds-focusable"
      data-variant={variant}
      data-focused={focused ? 'true' : undefined}
      disabled={disabled}
      onClick={onClick}
    >
      {icon ? <Icon name={icon} size={32} /> : null}
      {children}
    </button>
  );
}
