import React from 'react';

const ITEMS = [
  { dir: 'up', arrow: '↑', name: 'Статус', note: 'уведомления, вопрос' },
  { dir: 'left', arrow: '←', name: 'Комната', note: 'входы, устройства' },
  { dir: 'right', arrow: '→', name: 'Контент', note: 'полка, продолжить' },
  { dir: 'down', arrow: '↓', name: 'Библиотека', note: 'все приложения, настройки' },
];

export function Compass({ centre = 'Главная' }) {
  return (
    <div className="ds-compass">
      <div className="ds-compass__center">{centre}</div>
      {ITEMS.map((p) => (
        <div className="ds-compass__pt" data-dir={p.dir} key={p.dir}>
          <b>{p.arrow} {p.name}</b>
          <span style={{ color: 'var(--fg-2)' }}>{p.note}</span>
        </div>
      ))}
    </div>
  );
}
