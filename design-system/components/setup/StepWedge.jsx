import React from 'react';

export function StepWedge({ value, focusedSquare, onChange }) {
  const squares = [1, 2, 3, 4, 5, 6, 7, 8, 9];
  return (
    <div>
      <div className="ds-wedge" role="radiogroup" aria-label="Калибровка стены">
        {squares.map((k) => (
          <div
            key={k}
            className="ds-wedge__sq ds-focusable"
            style={{ '--k': k }}
            tabIndex={0}
            role="radio"
            aria-checked={value === k}
            data-selected={value === k ? 'true' : undefined}
            data-focused={focusedSquare === k ? 'true' : undefined}
            onClick={() => onChange && onChange(k)}
          >
            {k}
          </div>
        ))}
      </div>
      <p className="ds-wedge__help">Нажмите OK на первом квадрате, который отличается от стены.</p>
    </div>
  );
}

// Proposed mapping, not measured: the first distinguishable square k becomes the floor 1..5.
export function floorFromSquare(k) {
  return Math.min(5, Math.max(1, Math.ceil(k / 2)));
}
