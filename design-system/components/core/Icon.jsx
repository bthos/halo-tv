import React from 'react';

// Lucide icons, linked from a CDN and painted with currentColor. Nothing is drawn by hand.
const BASE = 'https://cdn.jsdelivr.net/npm/lucide-static@0.469.0/icons/';

export function Icon({ name, size = 32, label }) {
  return (
    <span
      className="ds-icon"
      role={label ? 'img' : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
      style={{ width: size, height: size, '--ds-icon-url': `url(${BASE}${name}.svg)` }}
    />
  );
}
