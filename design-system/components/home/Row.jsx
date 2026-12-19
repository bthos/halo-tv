import React from 'react';

export function Row({ title, hint, children }) {
  return (
    <section className="ds-row">
      <div className="ds-row__head">
        <h2 className="ds-row__title">{title}</h2>
        {hint ? <span className="ds-row__hint">{hint}</span> : null}
      </div>
      <div className="ds-row__tiles">{children}</div>
    </section>
  );
}
